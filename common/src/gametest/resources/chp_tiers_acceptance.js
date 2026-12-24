// Based on Create Tiers v0.4.0 examples/kubejs/startup_scripts/example.js.
// The high limit deliberately exceeds CE's default output. The low limit
// provides a distinct registered component for speed-limit regressions.
CreateTiers.registerTiers([
    { name: 'chp_low', maxRPM: 1, maxSU: 1, shaftColor: 0x777777, cogwheelColor: 0x777777, displayName: 'CHP low' },
    { name: 'chp_acceptance', maxRPM: 256, maxSU: 8192, shaftColor: 0xAAAAAA, cogwheelColor: 0xAAAAAA, displayName: 'CHP acceptance' }
])
