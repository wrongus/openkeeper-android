# OpenKeeper for Android

Android-based app for OpenKeeper updated daily with newest updates to the core

Tested on Android 16 with ARM processor. Happy

**State: early.** Importing and converting the game works on a phone, playing is being tried out.
OpenKeeper itself is also unfinished, so parts of the original game are missing or differ.

## Get the APK

Download the latest APK from the Releases page.
Every build installs over the last one and keeps the converted game.

## Bring in the game

1. Install Dungeon Keeper 2 on a PC.
2. Copy the installed folder (the one with `Data` in it) to the phone over USB, or zip it and copy the zip.
3. In the app, choose the folder or the zip. The files are copied and converted once, which takes several minutes.
   You can delete your copy from the phone afterwards.

## Controls

| In the dungeon | |
| --- | --- |
| Tap | Left click: pick up, dig a tile, place, cast, press a button |
| Two-finger tap | Right click where the first finger is: drop, slap, cancel |
| Drag | Move the map |
| Hold, then drag | Mark an area to dig. With a room or the sell tool picked, just drag |
| A second finger while marking | Call it off |
| Pinch / twist | Zoom / turn |
| **Move / Dig** button | Switches what one finger does when it drags |
| **Cancel** button | Puts the picked room, spell or trap away |
| **Debriefing** button | Shows up when a level is over and the game says to press Space |
| Back gesture | Game menu, or skip a movie |

| Possession Controls | |
| --- | --- |
| Vitrual Stick | Walk, push to the rim to run |
| Drag | Look around |
| Tap, or hold **Attack** | Attack |
| **Fight**, **Spell 1-3** | Choose the attack |
| **Leave** | Leave the creature |

## Gamepad

Connect one over Bluetooth or USB. The on-screen buttons go away while it is in use, and come back with a touch.

| | In the dungeon | Inside a creature |
| --- | --- | --- |
| Left stick | Move the map | Walk |
| Right stick | Move the hand | Look around |
| D-pad | Move the hand slowly | Fight, spell 1-3 |
| **A** | Left click, hold and move to mark an area | Attack |
| **B** | Right click: slap, drop, cancel | Leave the creature |
| **X** | Go to the dungeon heart | Attack |
| **Y** / Select | Full screen map | |
| **LB** / **RB** | Turn | Previous / next attack |
| **LT** / **RT** | Zoom out / in | Run / attack |
| Left stick click | Go to the next fight | |
| Right stick click | Hand to the middle of the screen | |
| Start | Game menu | Game menu |

In menus both sticks move the hand, **A** selects and **B** goes back.

## If something goes wrong

Use Share Log Files, and post an issue on git
## Licence

The letters are [Grenze and Grenze Gotisch](https://github.com/Omnibus-Type) under the SIL Open Font License, see `app/src/main/assets/fonts`.

GPL-3.0 or later, like OpenKeeper. Dungeon Keeper is a trademark of Electronic Arts, which has nothing to do with this.
