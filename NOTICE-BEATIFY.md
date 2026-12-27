# Beatify

Beatify is a modified version of BitChord.

Modified by unitymayank, based on BitChord by Kushagra Singh
(https://github.com/kushagrasinghx/BitChord).

Licensed under the GNU General Public License v3.0. See LICENSE.
If you distribute Beatify, you must also provide its complete source under GPLv3
and keep this notice and the original copyright notices.

## Automix beat model

Automix beat and downbeat tracking uses Beat This! (final0 checkpoint,
quantized to int8 MatMuls as `beat_this_final0_q8.onnx`), by Francesco
Foscarin, Jan Schlüter and Gerhard Widmer, Institute of Computational
Perception, Johannes Kepler University Linz (ISMIR 2024). Code and weights:
https://github.com/CPJKU/beat_this — MIT License. The model is not bundled
in the APK; the app downloads it optionally from Settings and verifies its
SHA-256 before use. Upstream notes some training data contains copyrighted
music or limited Creative Commons material; see the upstream README.
