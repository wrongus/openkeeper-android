# OpenKeeper for Android

An Android app that plays Dungeon Keeper 2 through [OpenKeeper](https://github.com/tonihele/OpenKeeper),
the open-source remake, with touch controls. It is unofficial, and it contains no game files:
you need your own copy of Dungeon Keeper 2, for example from GOG.

Needs Android 16 and a 64-bit ARM phone.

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

## Sideways or upright

Pick how you hold the phone under **Options** on the start screen. Upright, the rooms, spells and creatures are below the map
instead of next to it, and the view reaches further up and down. It takes effect the next time you press **Play**.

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

| Inside a creature | |
| --- | --- |
| Stick | Walk, push to the rim to run |
| Drag | Look around |
| Tap, or hold **Attack** | Attack |
| **Fight**, **Spell 1-3** | Choose the attack |
| **Leave** | Leave the creature |

## Game controller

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

## Saving

Open the game menu and pick **Save**. Tap the name to change it, or select an older save to replace it. **Load** in the same
menu brings a save back, and so does **Load game** in the main menu.

It works for every level that you play alone, not for games over the network. The saves stay when you update the app, but
Android deletes them when you uninstall it.

## If something goes wrong

Use **Share log files** on the start screen. `game.log` holds the last run, `setup.log` the import and conversion.

## How it works

- `port/port.py` takes OpenKeeper's source at the commit in `upstream.properties`, leaves out the desktop windows,
  and changes the few places Android can't handle. It stops with a message if OpenKeeper changed underneath an edit.
- `port/overlay` replaces whole OpenKeeper files, and adds the bridge to the touch controls.
- `port.py` also makes the upright menus and in-game interface out of OpenKeeper's own, see `portrait_hud` and `portrait_menu`.
- `app/src/main/java/okandroid` has the app itself and stand-ins for Java parts that Android lacks.

- "Check on Android" (`tools/check.sh`) runs the `check` build on an emulator after each push. Android checks all
  classes, then `CheckActivity` starts the engine and tries the menus, shaders, network and sound without game files.

- "Follow OpenKeeper" (`.github/workflows/update.yml`) looks for new changes in OpenKeeper once a day. It runs the
  checks above with them. If they pass, it puts the new commit in `upstream.properties` and publishes a build. If not,
  nothing gets published, and it opens an issue. It leaves that version alone until there is a newer one, or until you
  start it by hand under Actions. Disable the workflow there to stay on one version.
- The app's start screen asks GitHub for the newest build, and for OpenKeeper's changes that aren't in one yet.

`app/sideload.keystore` and its password are public on purpose. They only make builds updatable. Use your own key,
kept out of the repository, before sharing builds with other people.

## Licence

The letters are [Grenze and Grenze Gotisch](https://github.com/Omnibus-Type) under the SIL Open Font License, see `app/src/main/assets/fonts`.

GPL-3.0 or later, like OpenKeeper. Dungeon Keeper is a trademark of Electronic Arts, which has nothing to do with this.
