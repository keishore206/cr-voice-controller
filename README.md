# CR Voice Controller: voice-to-action for Clash Royale

> **PS-AI-01 · Clash of Commits hackathon.** Say **"Giant right bridge, then Musketeer right"** and the controller finds both cards in your hand, waits for elixir and deploys them on your phone. Everything runs **offline** on a Windows laptop.

**Demo video (2:58):** [docs/demo.mp4](docs/demo.mp4). A full Training Camp match played by voice only, with 27 of 27 commands deployed, a median reaction of 179 ms and zero screen touches.

## How it works
```
Mic ─► Offline speech recognizer (Windows SAPI, strict grammar: your 8 deck cards × arena spots)
          │  "giant right bridge then musketeer right"
          ▼
     Command parser (rules + fuzzy match) ─► [(giant, right bridge), (musketeer, right)]
          │
          ▼
     Executor ◄── Vision thread (25 fps): hand cards via OpenCV template matching, elixir via pixel colour
          │        • finds which slot holds the card
          │        • waits for enough elixir, then fires
          ▼
     Tap card slot ─► tap arena point   (mouse click through the scrcpy mirror)
          │          └─ verify on screen (card left slot / elixir dropped), else retry with an ADB swipe over USB
          ▼
     Live overlay: heard text, parsed actions, hand, elixir bar, reaction time in ms, action log
```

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

No mic? Type the same command in the overlay box. `run.bat --adb` taps over USB only. Every voice event and result is logged to `voice_log.txt`.

> Use it in **Training Camp or friendly battles only**, never in ranked play.

## Demo video tools (`video/`)
The demo was recorded with these scripts. A coach picks each move, **Kokoro TTS** (female voice `af_sarah`) speaks it, the same offline recognizer hears that audio, and the normal controller deploys the card.
- `powershell -File video\get_assets.ps1` downloads the Kokoro model and caption fonts, then `pip install kokoro-onnx soundfile` (ffmpeg needs to be on PATH).
- `python video\test_kokoro_asr.py` checks that the recognizer understands every coach line.
- With the Training Camp dialog open: `python video\demo_record.py` minimizes all windows, records the screen with ffmpeg, clicks OK and plays the match.
- `python video\make_video.py` adds the intro/outro cards, word-by-word captions and Kokoro audio, trimmed to under 3 minutes.

## Credits
scrcpy (Apache-2.0) · Android platform-tools/adb · OpenCV · Microsoft System.Speech · mss · RapidFuzz · NumPy · Kokoro-82M / kokoro-onnx · Poppins & Bebas Neue fonts (OFL).
Clash Royale © Supercell. This is a fan project, not affiliated with or endorsed by Supercell. The card images in `cards/` are small templates captured from our own screen and used only for matching.
