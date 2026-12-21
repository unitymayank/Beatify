# Learned from: Constellation lyric animation (Dev's reference HTML)

- Source: constellation_animation-b34ffea8-517e6b07.html, a single-file HTML canvas animation Dev sent on 2026-12-21. It lives in /downloads, not in this repo, so the line numbers below are that file's.
- Commit: no git
- Studied: 2026-12-21
- Goal: rebuild Constellation's fullscreen lyrics motion in sharedUi/src/jvmSharedMain/.../player/ConstellationLyrics.kt from the reference's actual behaviour, after two motion models built from description were rejected.
- License: none found (owner-supplied reference; the behaviour was reimplemented, no code copied)

## Map
- Entry point: :111, the rAF loop calls scene(t) then words(t), with t = audio currentTime % L (L = 9 s, :20).
- Where new things go: words() :80 draws every word in one pass; scene() :45 is the background; N :22 is the demo's word list.

## Commands
- Test: not run (no build and no test in the file; it is a browser animation)
- Lint / type check: not run

## Rules
- Every word owns a fixed point (px,py), a start time and a label side dir; nothing is translated as a group · consistent · :22
- Consecutive points are a random walk with a near-constant step: 79 to 141 px on the 506 px stage, about 98 on average, so roughly 0.11 of the stage width or 0.194 of its height per step, with only slight variation · consistent · :22-:26
- All eighteen points sit inside x 169 to 653 and y 165 to 376, a band 0.20 to 0.76 of the width and 0.33 to 0.74 of the height across the middle, never in the corners · consistent · :22-:26
- Arrival: grow = ease(age/0.25), so a word pops in over 250 ms · consistent · :85
- Recession: m = ease((t - nextStart)/0.35), nextStart being the next word's start and 99 for the last · consistent · :85
- Font size = mix(34,15,m) * mix(0.75,1,grow) · consistent · :98
- Weight 700 while m < 0.5, 500 after · consistent · :98
- Colour ramps rgb(222,169,6) gold at m=0 to rgb(226,226,212) pale at m=1 · consistent · :41
- Label sits at (px+dx, py + dir*mix(46,28,m)), gliding 18 px toward its own point as it recedes · consistent · :101
- The connecting line draws from the previous point to this one over ease(age/0.22) = 220 ms, width mix(2.2,1,m), alpha mix(0.85,0.2,m) · consistent · :87 :88
- Word alpha = out * grow * mix(1,0.85,m) * (1 - clamp((t-nextStart-1.3)/0.7)): fades over 0.7 s starting 1.3 s after the next word begins · consistent · :97
- Dot radius mix(15*grow,7,m), glow mix(16,4,m) · consistent · :96
- Arrival ring at radius 8+18*grow, alpha (1-m)*0.3, drawn only while m < 1 · consistent · :92 :93
- Text is blurred by (1-grow)*8 px while growing, with a dark shadow of blur 8 · consistent · :99 :100
- The whole stage clears with out = 1-clamp((t-8.75)/0.22) before the loop restarts · consistent · :81
- Background camera drift is 5 px across and 4 px down over the loop · consistent · :51
- All numbers are in the file's own 864x506 stage pixels · consistent · :20
- Draw order inside words(), per word in time order: link, ring, dot, label · consistent · :83 :103

## Examples to copy
- The per-word draw pass: words() :83-103, one loop, one word at a time, everything driven by age and m.
- Easing and mixing: ease = 1-(1-clamp(v))**3 and mix = p+(q-p)*m at :40.

## Traps
- The demo's last word "shape" uses 72 px and a 79 px offset (:98, :101). That is a one-off flourish for the closing word, not a rule.
- next = 99 for the last word (:85) means the final word never recedes inside the demo. In the app the line's own end has to stand in for that 99.
- out is tied to the 9 s loop (:20, :81). In the app it has to be tied to the line, not to a loop, or the last word never clears.
- prefers-reduced-motion (:29) is applied to the background drift only (:51-:63), never to the words.
- The 98 px step only keeps labels apart because the file's stage is 864 wide and its labels are 15 px. At our scale a seven-letter label is about as wide as the step, so the placement has to require the wider of the two receded label widths plus a margin, not just the step length.

## Corrections
- 2026-12-21: Dev measured the N array and corrected the geometry: consecutive points are about 98 px apart, not half a frame. My first pass at this spread the stars over the whole frame, which turned every link into a beam across the screen. The two step-length rules above are the fix; the direction stays free.
- 2026-12-21: Dev rejected two models built from description alone: a chain lighting each word where it sat, then a chain gliding under a fixed focus. Both were wrong. The bright word jumps from point to point, the line trails behind it, and the words it has passed stay where they landed, shrinking and fading.
- 2026-12-21: the text blur at :100 is not reproduced in the app. Compose has no cheap per-frame text blur, so the pop is scale and alpha only. Recorded as a known difference, not as a rule.

## Not studied
- The embedded audio data URI at :18 and the play/fullscreen wiring at :113-118.
- Font loading beyond the Figtree weights at :7 and :30.
- The rounded stage frame and the equaliser at :43 and :68-:70, which are demo chrome rather than the lyric motion.
