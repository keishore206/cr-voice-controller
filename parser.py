"""Natural callout -> list of actions.  'Drop Valkyrie in the middle, then Fireball the right bridge'"""
import re

from rapidfuzz import fuzz, process

import cards

SPLIT = re.compile(r"\b(?:then|and then|and|after that|also|next)\b|[,;.]")
FILLER = {"drop", "play", "put", "place", "deploy", "send", "use", "cast", "throw", "in", "the",
          "on", "at", "to", "a", "of", "it", "please", "now", "go", "my", "our"}
POS_WORDS = {"left", "right", "bridge", "middle", "center", "centre", "mid", "king", "tower",
             "behind", "back", "front", "enemy", "their", "opponent", "opposite", "lane", "own"}
SPECIAL_WORDS = {"cancel", "stop", "clear", "again", "same", "repeat", "cycle"}


def normalize(text):
    text = text.lower().replace("-", " ").replace("p.e.k.k.a", "pekka")
    return re.sub(r"[^a-z ,;.]", " ", text)


def find_card(seg, deck):
    allowed = set(deck) if deck else None
    phrases = [(p, c) for p, c in cards.all_phrases() if allowed is None or c in allowed]
    for p, c in phrases:                         # exact phrase, longest first
        if re.search(rf"\b{re.escape(p)}\b", seg):
            return c, p
    words = [w for w in seg.split() if w not in FILLER and w not in POS_WORDS]
    if not words:
        return None, None
    cand = {p: c for p, c in phrases if len(p) >= 4}
    best = process.extractOne(" ".join(words), list(cand), scorer=fuzz.partial_ratio)
    if best and best[1] >= 80:
        return cand[best[0]], best[0]
    return None, None


def find_position(seg, card):
    w = set(seg.split())
    spell = card is not None and cards.can_go_anywhere(card)
    own = bool(w & {"my", "our", "own"})
    enemy = bool(w & {"enemy", "their", "opponent", "opposite", "his"})
    side = "left" if "left" in w else "right" if "right" in w else None

    if "bridge" in w:
        return f"{side or 'left'} bridge"
    if w & {"behind", "back"}:
        if "king" in w:
            return "behind king"
        if "tower" in w and side:
            return f"behind {side} tower"
        return f"back {side}" if side else "behind king"
    if "king" in w:
        if enemy or (spell and not own):
            return "enemy king"
        return "front king"
    if "tower" in w:
        side = side or "left"
        if enemy or (spell and not own):
            return f"enemy {side} tower"
        return f"{side} tower"
    if side:
        return f"enemy {side}" if enemy else side
    if w & {"middle", "center", "centre", "mid"}:
        return "enemy middle" if enemy else "middle"
    return "middle"


def parse(text, deck=None):
    """Returns list of dicts: {'kind':'play','card':..,'pos':..} | {'kind':'cancel'|'repeat'|'cycle'}"""
    text = normalize(text)
    actions = []
    for seg in SPLIT.split(text):
        seg = " ".join(seg.split())
        if not seg:
            continue
        w = set(seg.split())
        if w & {"cancel", "stop", "clear"}:
            actions.append({"kind": "cancel"})
            continue
        if w & {"again", "repeat"} or seg == "same":
            actions.append({"kind": "repeat"})
            continue
        if "cycle" in w:
            actions.append({"kind": "cycle"})
            continue
        slot_hit = next(((p, i) for p, i in cards.SLOT_PHRASES.items() if re.search(rf"\b{p}\b", seg)), None)
        if slot_hit:  # "card two left bridge" -> play whatever is in slot 2
            rest = seg.replace(slot_hit[0], " ")
            actions.append({"kind": "play", "card": None, "slot": slot_hit[1], "pos": find_position(rest, None)})
            continue
        card, phrase = find_card(seg, deck)
        if card is None:
            # "... and right bridge" -> position-only segment applies to previous card
            if actions and actions[-1]["kind"] == "play" and w & POS_WORDS:
                actions.append({"kind": "play", "card": actions[-1]["card"],
                                "pos": find_position(seg, actions[-1]["card"])})
            continue
        rest = re.sub(rf"\b{re.escape(phrase)}\b", " ", seg)
        actions.append({"kind": "play", "card": card, "pos": find_position(rest, card)})
    return actions


def grammar_words(deck=None):
    """Vocabulary for the constrained speech recognizer."""
    words = set(FILLER) | POS_WORDS | SPECIAL_WORDS | {"then", "and", "after", "that", "also", "next", "their"}
    for p, c in cards.all_phrases():
        if not deck or c in deck:
            words |= set(p.split())
    return sorted(words)


if __name__ == "__main__":
    tests = [
        "Drop Valkyrie in the middle, then Fireball the right bridge",
        "hog left bridge",
        "log their left tower",
        "skeletons behind king and musketeer back right",
        "zap enemy king",
        "cancel",
        "same again",
        "knight left",
    ]
    for t in tests:
        print(f"{t!r:60} -> {parse(t)}")
