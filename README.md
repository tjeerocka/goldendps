# GoldenDPS

A DPS, damage and healing meter for groups and individuals.

- **Solo**: works on its own. No party is needed and nothing is sent anywhere.
- **Groups**: party members who run GoldenDPS share their numbers through RuneLite Party, so everyone sees
  the whole group. Works great with the **Hub Party Panel** plugin: both use the
  same RuneLite party, so joining once is enough.

## Features

- **Meter overlay**: damage, DPS, healing or damage taken per player. Right-click it to switch mode, show only
  bosses, switch between fight and session, or report.
- **Boss meter**: DPS over the boss time only, with your PB pace while the boss lives.
- **Side panel** with three tabs. **Fight**: any fight with its DPS and players; click a player for the breakdown per
  weapon, spec and spell, healing and damage taken. **Stats**: kills per hour, and your stats per monster with a
  search box. **Party**: join, leave and see who is in it. Accuracy counts the splashes of your spells as misses.
- **Personal bests and monster stats** per boss, raid and Barrows run, solo and party kept apart.
- **Raids and Barrows**: the whole raid or run is one fight, and every boss or brother also gets its own.
- **Defence**: after a spec that lowers defence (DWH, Elder maul, BGS, Arclight and more), the monster shows
  its defence above its head: "Def 120/246" in red, and its magic defence in blue ("Magic defence 130/150") after Seercull,
  Accursed sceptre or Eye of ayak. Counts your party's specs, boss limits and raid scaling.
- **Hit chance**: your chance to hit the monster you attack ("Hit chance 78%"), with the game's formula:
  levels, prayers, gear, attack style, set effects, slayer task and the monster's defence after specs. With
  your special attack on, it shows the spec's chance. Uses RuneLite's Slayer plugin for your task.
- **Report to party**: sends the damage or healing to the RuneLite party chat. The party leader sends a
  report after every boss kill (setting **Auto boss report**).
- **Hitsplat colours** (off by default): your red hitsplats and your max hits in colours you pick. The game uses the
  same image for the damage you take, so that changes too; the number stays white. A new colour shows after
  logging out and back in.
- **Themes**: Classic, Golden, Midnight or Colour-blind friendly (orange, blue and white instead of red and green)
  for the side panel and the colours above monsters (setting **Theme**).
- **Fun extras** in group fights: a crown over the MVP and a burger or fries over the top healers.

## Good to know

- Each player counts their own hits, because the game only shows which hitsplats are yours. Players without
  GoldenDPS are estimated from their attack animations (marked with `~`).
- A fight pauses after 10 seconds without hits and ends when the boss dies or after 5 minutes. Times match
  the game's own times ("Fight duration: 0:54.60").
- Joining a party is up to you. The settings **Raid party** (join your raid team's party) and **Own party**
  are off by default.
- Plugins may not send game chat messages, so reports only go to the party chat.
- History and PBs are saved in `.runelite/plugin-data/goldendps/`.

## Credits

- Monster stats, boss phases and the ammunition of ranged weapons come from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki)
  (CC BY-NC-SA 3.0), through the data of its DPS calculator.
- The boss id list is taken from RuneLite's DPS Counter plugin (BSD 2-Clause).
