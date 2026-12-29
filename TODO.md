# To do

## First, with real AirPods

- [ ] Open the control channel on a phone and save the diagnostic report
- [ ] Check each listening mode by ear, not only by the reported value
- [ ] Adaptive balance: does moving right really cancel more?
- [ ] Ear detection: pause, resume, one bud, both buds, case
- [ ] Conversation awareness: is the volume restored every time?
- [ ] Head gestures: tune the thresholds with real heads
- [ ] Press actions: do claims survive a reconnection?
- [ ] Is a rename shown by other devices?
- [ ] Open the case next to the phone: does the popup come, how fast, and only once per opening?
- [ ] Do the AirPods connect by themselves when the case is opened? Then both causes of the popup meet
- [ ] Put the buds back while listening: no popup should appear
- [ ] Does the popup open in the background on phones by Xiaomi, OPPO, vivo and Samsung?
- [ ] How do the haptic effects feel on different phones?
- [ ] Battery use of buds and phone over a day

## Then

- [ ] Try `:bridge` on a rooted phone; consider Qualcomm stacks
- [ ] Android 10 and 11: scanning in the background, also for the popup (limited by the location permission)
- [ ] Wait for the case again after Bluetooth was restarted while the app was not running
- [ ] Translations; all texts are in `strings.xml`
- [ ] Camera remote (documented for this model, not implemented)
- [ ] Automated tests for tile, widget and companion service

## Decided

- The original LibrePods apps (`android`, `linux`, `root-module-manual`, `extras`, `imgs`) stay in the repository, unchanged. They are not part
  of the Auralis build.
