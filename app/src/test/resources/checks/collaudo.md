# Still to see on the Fold

Things the emulator can't show, checked by hand on the Galaxy Z Fold 8 Ultra.

## The service

- [ ] Switching on Collaudo in Accessibility, then Walk an app opens the app with the pill showing
- [ ] Outside a walk, nothing: no pill, no ticks

## The walk

- [ ] Each shape fills a step and ticks: cover upright, cover turned, main upright, main turned
- [ ] Half-folded is recognised from the hinge (the coarse sensor reports about 90°)
- [ ] The pill is never in the pictures
- [ ] Tap the pill takes the shape again; hold finishes the walk
- [ ] The tile walks the app in front, and closes the shade
- [ ] An app that never stops moving (Solco's settings, Fold Widgets' previews) is still taken within a few seconds

## The findings

- [ ] Riserva on the main screen turned: Power saving, which the emulator wrongly flagged, is not flagged here
- [ ] Bars: the status bar on the cover and the taskbar on the main screen are read as bars
- [ ] No false "cut off" on long text that wraps normally

## To the end (Fino in fondo)

- [ ] Fold Taskbar on the cover turned: the switches and shape rows below the first screenful are now read, and anything wrong there is found
- [ ] While a shape's lists are read, the pill says "Hold still: reading to the end", and each list is back at the top before the next shape is asked for
- [ ] A long list (Fold Widgets' settings, Nodo's knots) is read in a few seconds, not tens
- [ ] A fault lower down shows its own screenful when chosen in the results
- [ ] Turning the phone mid-read stops reading, says so, and the shape isn't counted clean for Officina
- [ ] Switching off "Read every list to the end" in the Workshop gives the old walk, at rest only

## Officina

- [ ] After a walk, the app's bench in Officina shows it, and the matching Shapes checks are ticked

## Shapes

- [ ] Cover upright: the list, a walk in a sheet
- [ ] Cover turned and main screen: list and walk side by side, each scrolling
