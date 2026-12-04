# CR Voice Controller: voice-to-action for Clash Royale

> **PS-AI-01 Â· Clash of Commits hackathon.** Say **"Giant right bridge, then Musketeer right"** and the controller finds both cards in your hand, waits for elixir and deploys them on your phone. Everything runs **offline** on a Windows laptop.

**Demo video (2:58):** [docs/demo.mp4](docs/demo.mp4). A full Training Camp match played by voice only, with 27 of 27 commands deployed, a median reaction of 179 ms and zero screen touches.

**Try it in the browser:** [keishore206.github.io/cr-voice-controller](https://keishore206.github.io/cr-voice-controller/) ([auto demo](https://keishore206.github.io/cr-voice-controller/?auto=1)) Â· or deploy your own copy: [![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/keishore206/cr-voice-controller)

## Web demo (`web/`)
The same command-center UI and the same command parser, running in a browser with a **simulated arena** in place of the phone (no game assets). Tap **"Tap to talk"** and say a command (Chrome or Edge), type one, or press **â–¶ Auto demo**.
- `web/parser.js` is a line-for-line port of `parser.py`; `web/cards.js` and `web/index.html` are generated from `cards.py` and `ui/neon.html` by `python web/build.py`, so the web and desktop versions stay in sync.
- `web/sim.js` simulates the hand (4 cards + next), elixir (2Ã— speed), deploys, tower damage and card cycling, and drives the UI through the same API the desktop app uses.
- Browser speech recognition is used here; the desktop app's recognizer and AI noise filter run fully offline.
- Hosting: `render.yaml` publishes `web/` as a Render static site; the `gh-pages` branch (a copy of `web/`, made with `git subtree split --prefix web`) serves it on GitHub Pages.

## How it works
```
Mic â”€â–º Offline speech recognizer (Windows SAPI, strict grammar: your 8 deck cards Ã— arena spots)
          â”‚  "giant right bridge then musketeer right"
          â–¼
     Command parser (rules + fuzzy match) â”€â–º [(giant, right bridge), (musketeer, right)]
          â”‚
          â–¼
     Executor â—„â”€â”€ Vision thread (25 fps): hand cards via OpenCV template matching, elixir via pixel colour
          â”‚        â€¢ finds which slot holds the card
          â”‚        â€¢ waits for enough elixir, then fires
          â–¼
     Tap card slot â”€â–º tap arena point   (mouse click through the scrcpy mirror)
          â”‚          â””â”€ verify on screen (card left slot / elixir dropped), else retry with an ADB swipe over USB
          â–¼
     Neon command center: phone mirror in a glowing frame, heard text, parsed action, elixir, hand,
     result + reaction time, and an animated AI sphere that reacts to your voice
```

![Neon AI command center](docs/neon_ui.png)

The UI (`neon_ui.py` + `ui/neon.html`, shown with pywebview / Edge WebView2) docks the scrcpy mirror inside the left frame. The sphere is drawn live on a canvas and changes with the controller's state:

| State | When | Sphere |
|---|---|---|
| Standby | no battle on screen | calm, dim purple-blue, slow |
| Idle | in battle, quiet | slow rotation, gentle pulse |
| Listening | mic level / partial speech | expands, side waveforms follow your voice |
| Processing | command parsed, waiting to fire | fast swirl, brighter magenta particles |
| Executing | card deployed | bright pulse, cyan flash and shockwave; the card's hand tile flashes |

`run.bat --classic` opens the old compact tkinter panel instead.

### AI noise filter (noisy rooms)
```
mic 16 kHz â”€â–º DTLN neural noise suppression â”€â–º Silero VAD voice gate â”€â–º auto gain â”€â–º recognizer
             (2 small LSTM nets, 8 ms hops)     (speech / no speech)    (steady level)
```
`denoise.py` runs both models with onnxruntime on the CPU (about 2.3 ms per 8 ms of audio) and streams the cleaned audio into the recognizer. Between commands the recognizer gets near-silence, so it detects the end of a command right away instead of waiting for the noise to stop. The UI chip shows how many dB of room noise are removed. Turn it off with `run.bat --no-denoise`.

Offline test (`tests/noise_eval.py`): 19 spoken commands mixed with background noise, correct commands:

| Condition | Raw mic | AI filter |
|---|---|---|
| Quiet room | 19/19 | 19/19 |
| People talking, 10 / 5 / 0 dB | 10 / 6 / 3 | **16 / 9 / 5** |
| Fan + hum, 10 / 5 / 0 dB | 18 / 7 / 1 | **17 / 17 / 17** |
| **Total** | **48 %** | **75 %** |

Live streaming test (`tests/stream_latency.py`, end of speech â†’ result): quiet 580 ms raw vs 647 ms filtered; with a fan at 5 dB the raw mic got 0 of 10 (the noise kept every command open) and the filter got 9 of 10 at 697 ms. Models: DTLN (Westhausen & Meyer, MIT) and Silero VAD (MIT), see `models/README.md`.

| Part | Tech |
|---|---|
| Phone mirror + touch | [scrcpy](https://github.com/Genymobile/scrcpy) over USB, with ADB swipe as a fallback |
| Speech | Windows offline recognizer (System.Speech) with a constrained grammar. Noise handling: low-confidence acceptance for full commands, a stalled-partial fallback, and a "too noisy" warning |
| Hand detection | OpenCV template matching against your 8 learned cards |
| Elixir | Pixel-colour sampling along the elixir bar (<1 ms) |
| Positions | Calibrated from the bridges, towers and king, so it works on any phone resolution |

## Setup (Windows, one time)
1. Install Python 3.10+ (tick "Add to PATH"), turn on **USB debugging** on the phone and plug it in.
2. Run `setup.bat`. It downloads scrcpy/adb into `tools/`, installs the Python packages and checks everything.
3. Start a **Training Camp** match in Clash Royale.
4. `run.bat cal`: click the 11 points shown (hand cards, elixir bar, bridges, towers).
5. `run.bat learn`: name the 4 cards in your hand. Play a few, then repeat until all 8 are learned.
6. `run.bat test`: check that the hand and elixir are read correctly.

## Play
Run `run.bat`, then speak a **card + place**:

| Say | Does |
|---|---|
| "knight left bridge", "archers in the center" | Troop at that spot |
| "drop the giant on the right bridge then musketeer right" | Two chained actions |
| "fireball enemy right tower", "arrows enemy king" | Spells on the enemy side |
| "musketeer behind the king", "knight back left" | Defensive placements |
| "card two middle" | Plays whatever is in slot 2 |
| "same again" / "cycle" / "cancel" | Repeat / cheapest troop at the back / clear the queue |

Places: left/right bridge, middle/center, left, right, left/right tower, behind king, back left/right, front of king, enemy left/right tower, enemy king, enemy left/right/middle.

No mic? Type the same command in the box at the bottom right. `run.bat --adb` taps over USB only. Every voice event and result is logged to `voice_log.txt`.

### Wireless (no cable)
Laptop and phone on the same Wi-Fi, then on the phone: **Developer options â†’ Wireless debugging â†’ ON**.
- `run.bat pair`: finds the phone (or switches a USB-connected phone to Wi-Fi), pairs it with the 6-digit code if needed, and saves it to `device.json`.
- `run.bat wifi`: reconnects to the saved phone and starts the controller. The mirror uses a lighter stream (1024 px, 4 Mbit/s) to keep latency low.
- `run.bat usb`: back to the cable.

> Use it in **Training Camp or friendly battles only**, never in ranked play.

## Demo video tools (`video/`)
The demo was recorded with these scripts. A coach picks each move, **Kokoro TTS** (female voice `af_sarah`) speaks it, the same offline recognizer hears that audio, and the normal controller deploys the card.
- `powershell -File video\get_assets.ps1` downloads the Kokoro model and caption fonts, then `pip install kokoro-onnx soundfile` (ffmpeg needs to be on PATH).
- `python video\test_kokoro_asr.py` checks that the recognizer understands every coach line.
- With the Training Camp dialog open: `python video\demo_record.py` minimizes all windows, records the screen with ffmpeg, clicks OK and plays the match.
- `python video\make_video.py` adds the intro/outro cards, word-by-word captions and Kokoro audio, trimmed to under 3 minutes.

## Credits
scrcpy (Apache-2.0) Â· Android platform-tools/adb Â· OpenCV Â· Microsoft System.Speech Â· mss Â· RapidFuzz Â· NumPy Â· Kokoro-82M / kokoro-onnx Â· Poppins & Bebas Neue fonts (OFL).
Clash Royale Â© Supercell. This is a fan project, not affiliated with or endorsed by Supercell. The card images in `cards/` are small templates captured from our own screen and used only for matching.
