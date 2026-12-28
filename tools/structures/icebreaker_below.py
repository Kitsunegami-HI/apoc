"""What stands in the icebreaker under her main deck, but for the reactor hall and what icebreaker_rooms.py does beside it: the holds, the engines, the crew that
slept there, the central control; and aft the workshop, the hangar and what lies on deck (build_icebreaker.py; the rooms and what each is to tell are in
icebreaker_lines.DECKS). The house is icebreaker_house.py's.
"""
from __future__ import annotations

from icebreaker_rooms import Yard

# Boxes in open rooms and behind locks, counted by build_icebreaker.check; where people and infected stand.
BOXES, LOCKED = 0, 0
MARKERS: list = []


def furnish(w: Yard) -> None:
    pass
