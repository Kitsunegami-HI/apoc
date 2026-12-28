"""What stands in the icebreaker's house, from the main deck up: the mess and the changing room, the hospital, the frozen storey, the officers, the captain, the
bridge (build_icebreaker.py; the rooms and what each is to tell are in icebreaker_lines.DECKS). What is under it, aft and on deck is icebreaker_below.py's.
"""
from __future__ import annotations

from icebreaker_rooms import Yard

# Boxes in open rooms and behind locks, counted by build_icebreaker.check; where people and infected stand.
BOXES, LOCKED = 0, 0
MARKERS: list = []


def furnish(w: Yard) -> None:
    pass
