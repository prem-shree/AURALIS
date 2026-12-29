/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * Derives from LibrePods (l2c_fcr_hook.cpp), Copyright (C) 2025 LibrePods contributors,
 * GPL-3.0-or-later. Rewritten for Auralis with bounds checks, December 2026.
 *
 * Android's Bluetooth stack refuses the channel AirPods offer because the two sides cannot agree on
 * a retransmission mode ("Peer does not support our desired channel types"). The function that
 * decides this returns 0; the hook below turns that into 1. It changes no memory of the stack.
 *
 * A mistake in here would crash the Bluetooth process, so every step that could go wrong ends
 * without a hook instead.
 */
#include <android/log.h>
#include <elf.h>
#include <fcntl.h>
#include <link.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdint>
#include <cstring>
#include <optional>
#include <span>
#include <string>
#include <string_view>
#include <vector>

#include "xz.h"

#define LOG(...) __android_log_print(ANDROID_LOG_INFO, "AuralisBridge", __VA_ARGS__)

namespace {

// Interface of the Xposed framework.
using HookFunction = int (*)(void* function, void* replacement, void** backup);
using LibraryLoaded = void (*)(const char* name, void* handle);
struct NativeApi {
    uint32_t version;
    HookFunction hook;
    void* unhook;
};

constexpr std::string_view kFunction = "l2c_fcr_chk_chan_modes";
constexpr std::string_view kLibraries[] = {"libbluetooth_jni.so", "libbluetooth_qti.so"};
constexpr size_t kMaxSymbolBytes = 64u << 20;

HookFunction hookFunction = nullptr;
bool isHooked = false;
uint8_t (*original)(void* channel) = nullptr;

uint8_t acceptChannelModes(void* channel) {
    const uint8_t verdict = original != nullptr ? original(channel) : 0;
    return verdict != 0 ? verdict : 1;
}

using Bytes = std::span<const uint8_t>;

/** View on a table inside the file, or empty when it does not fit. */
template <typename T>
std::span<const T> table(Bytes file, uint64_t offset, uint64_t count) {
    if (offset > file.size() || offset % alignof(T) != 0) return {};
    if (count > (file.size() - offset) / sizeof(T)) return {};
    return {reinterpret_cast<const T*>(file.data() + offset), static_cast<size_t>(count)};
}

class ElfFile {
public:
    explicit ElfFile(Bytes file) : file_(file) {
        const auto headers = table<Elf64_Ehdr>(file, 0, 1);
        if (headers.empty() || memcmp(headers[0].e_ident, ELFMAG, SELFMAG) != 0) return;
        const Elf64_Ehdr& header = headers[0];
        if (header.e_ident[EI_CLASS] != ELFCLASS64 || header.e_machine != EM_AARCH64) return;
        sections_ = table<Elf64_Shdr>(file, header.e_shoff, header.e_shnum);
        if (header.e_shstrndx < sections_.size()) names_ = &sections_[header.e_shstrndx];
    }

    const Elf64_Shdr* section(std::string_view name) const {
        if (names_ == nullptr) return nullptr;
        for (const Elf64_Shdr& candidate : sections_) {
            if (text(*names_, candidate.sh_name) == name) return &candidate;
        }
        return nullptr;
    }

    Bytes content(const Elf64_Shdr& section) const {
        return table<uint8_t>(file_, section.sh_offset, section.sh_size);
    }

    /** Address of the only function whose name contains [part]; ambiguity counts as not found. */
    std::optional<uint64_t> function(std::string_view part, const char* symbols, const char* strings) const {
        const Elf64_Shdr* symbolSection = section(symbols);
        const Elf64_Shdr* stringSection = section(strings);
        if (symbolSection == nullptr || stringSection == nullptr) return std::nullopt;
        std::optional<uint64_t> found;
        for (const Elf64_Sym& symbol : table<Elf64_Sym>(file_, symbolSection->sh_offset, symbolSection->sh_size / sizeof(Elf64_Sym))) {
            if (ELF64_ST_TYPE(symbol.st_info) != STT_FUNC || symbol.st_value == 0) continue;
            if (text(*stringSection, symbol.st_name).find(part) == std::string_view::npos) continue;
            if (found.has_value() && *found != symbol.st_value) return std::nullopt;
            found = symbol.st_value;
        }
        return found;
    }

private:
    std::string_view text(const Elf64_Shdr& strings, uint32_t offset) const {
        const Bytes all = content(strings);
        if (offset >= all.size()) return {};
        const auto* start = reinterpret_cast<const char*>(all.data() + offset);
        return {start, strnlen(start, all.size() - offset)};
    }

    Bytes file_;
    std::span<const Elf64_Shdr> sections_;
    const Elf64_Shdr* names_ = nullptr;
};

/** Release builds keep their local symbols compressed in a section of their own. */
std::vector<uint8_t> unpack(Bytes compressed) {
    xz_crc32_init();
    xz_crc64_init();
    xz_dec* decoder = xz_dec_init(XZ_DYNALLOC, kMaxSymbolBytes);
    if (decoder == nullptr) return {};
    std::vector<uint8_t> output(compressed.size() * 8 + 4096);
    xz_buf buffer{compressed.data(), 0, compressed.size(), output.data(), 0, output.size()};
    xz_ret result = XZ_OK;
    while (result == XZ_OK) {
        result = xz_dec_run(decoder, &buffer);
        if (result == XZ_OK && buffer.out_pos == buffer.out_size) {
            if (output.size() >= kMaxSymbolBytes) break;
            output.resize(output.size() * 2);
            buffer.out = output.data();
            buffer.out_size = output.size();
        }
    }
    xz_dec_end(decoder);
    if (result != XZ_STREAM_END) return {};
    output.resize(buffer.out_pos);
    return output;
}

std::optional<uint64_t> findInFile(const std::string& path) {
    const int descriptor = open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (descriptor < 0) return std::nullopt;
    struct stat status{};
    void* mapping = MAP_FAILED;
    if (fstat(descriptor, &status) == 0 && status.st_size > 0) {
        mapping = mmap(nullptr, static_cast<size_t>(status.st_size), PROT_READ, MAP_PRIVATE, descriptor, 0);
    }
    close(descriptor);
    if (mapping == MAP_FAILED) return std::nullopt;

    const auto size = static_cast<size_t>(status.st_size);
    const ElfFile library(Bytes(static_cast<const uint8_t*>(mapping), size));
    std::optional<uint64_t> address;
    if (const Elf64_Shdr* packed = library.section(".gnu_debugdata")) {
        const std::vector<uint8_t> symbols = unpack(library.content(*packed));
        address = ElfFile(symbols).function(kFunction, ".symtab", ".strtab");
    }
    if (!address) address = library.function(kFunction, ".dynsym", ".dynstr");
    munmap(mapping, size);
    return address;
}

struct Loaded {
    std::string_view name;
    std::string path;
    uintptr_t base = 0;
    std::vector<std::pair<uintptr_t, uintptr_t>> code;
};

/** The dynamic linker knows where a library really is, whatever its segments look like in memory. */
int matchLibrary(dl_phdr_info* info, size_t, void* argument) {
    auto* wanted = static_cast<Loaded*>(argument);
    if (info->dlpi_name == nullptr || !std::string_view(info->dlpi_name).ends_with(wanted->name)) return 0;
    wanted->path = info->dlpi_name;
    wanted->base = info->dlpi_addr;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const auto& segment = info->dlpi_phdr[i];
        if (segment.p_type == PT_LOAD && (segment.p_flags & PF_X) != 0) {
            wanted->code.emplace_back(info->dlpi_addr + segment.p_vaddr, info->dlpi_addr + segment.p_vaddr + segment.p_memsz);
        }
    }
    return 1;
}

void hookLibrary(std::string_view name) {
    if (isHooked || hookFunction == nullptr) return;
    Loaded library{name, {}, 0, {}};
    if (dl_iterate_phdr(matchLibrary, &library) == 0) return;
    const auto offset = findInFile(library.path);
    if (!offset) {
        LOG("No unique %s in %s, nothing changed", kFunction.data(), library.path.c_str());
        return;
    }
    const uintptr_t address = library.base + *offset;
    bool isCode = address % 4 == 0;
    bool isInside = false;
    for (const auto& [start, end] : library.code) isInside |= address >= start && address < end;
    if (!isCode || !isInside) {
        LOG("The address found is not code, nothing changed");
        return;
    }
    const int result = hookFunction(reinterpret_cast<void*>(address), reinterpret_cast<void*>(acceptChannelModes), reinterpret_cast<void**>(&original));
    isHooked = result == 0;
    LOG("Hook %s", isHooked ? "installed" : "refused by the framework");
}

void onLibraryLoaded(const char* name, void*) {
    if (name == nullptr) return;
    for (const std::string_view library : kLibraries) {
        if (std::string_view(name).ends_with(library)) hookLibrary(library);
    }
}

}  // namespace

extern "C" [[gnu::visibility("default"), gnu::used]] LibraryLoaded native_init(const NativeApi* api) {
    hookFunction = api->hook;
    // The Bluetooth library may have been loaded before this module.
    for (const std::string_view library : kLibraries) hookLibrary(library);
    return onLibraryLoaded;
}
