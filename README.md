# The Tattletale and Mama

**Alpha.** A baby zombie for Minecraft servers who doesn't bite. He tells on you. Beat him within 15 seconds
or he calls his mama. They work for Java and Bedrock players on the same server.

| | |
|---|---|
| ![The Tattletale](cards/tattletale.png) | ![Mama](cards/mama.png) |

## What happens

1. **He spots you** and starts to sniffle. He never hurts you, but he keeps his distance. You can catch him on foot.
2. **Beat him in time** and that's the end of it.
3. **Take longer than 15 seconds** and he throws his head back and yells. His mama comes running, with his baby sister on her front.
4. **Mama has 60 health** (a normal zombie has 20) and hits for about 3 hearts on Normal difficulty, 2 on Easy. She's slow once she gets close.
5. **Beat her** and he runs off home.

Good to know:

- There's only ever one Mama at a time.
- Hiding up high doesn't end it. She waits below for a while.
- If there's nobody left to chase, she goes home after about 45 seconds.
- They ignore players in creative.
- **They only appear when an operator types a command.** Nothing changes in your world until then.

## Installing

Made for Paper 26.3 and Geyser 2.12.2. Download these from the
[releases page](https://github.com/nufegiyq/tattletale/releases) and put them in your server folder:

| File | Goes in |
|---|---|
| `Tattletale.jar` | `plugins/` |
| `TattletaleBedrock.jar` | `plugins/Geyser-Spigot/extensions/` |
| `tattletale.mcpack` | `plugins/Geyser-Spigot/packs/` |

Restart the server. Java players are offered the look when they join, straight from the release. Anyone who says
no sees plain zombies, but everything else works. If you don't have Bedrock players, you only need `Tattletale.jar`.

You don't need to download `tattletale-java.zip`. That's the file Java players get by themselves.

## Commands

For operators:

| Command | What it does |
|---|---|
| `/tattletale` | Brings the Tattletale |
| `/tattletale call` | Makes him call his mama right away |
| `/mama` | Brings Mama without being told on |
| `/tattletale stay`, `/tattletale walk` | Makes him stand still, or go again. `/mama` has the same two |
| `/tattletale remove`, `/mama remove` | Sends them both home, or only her |
| `/tattletale pack` | Reads the settings again and checks the Java download address |

How long he sniffles and how much health she has are in `plugins/Tattletale/config.yml`.

## What's been tested, and what hasn't

This is version 0.1.0, an alpha. Try it on a test server first, and keep backups.

- **Tested with a pretend player:** 32 checks, including being killed in time, hiding on a pillar, two Tattletales
  at once, a sealed room, running out of people to chase, and a server restart in the middle.
- **Not tested by a real player yet,** on Java or Bedrock. How they look and move has only been checked in drawings
  made from the same numbers the game gets.
- **Not tested:** more than one player at once.
- **Known limit:** Mama is taller than a normal zombie but fits through the same doorways, so hits to the very top of her hair miss.

Something odd? Please open an issue.

## Building them yourself

Needs Python 3, Java 25, and a Paper server that has been started once with Geyser installed.

    bash build.sh /path/to/your/paper-server

| Folder or file | What it is |
|---|---|
| `plug/` | The Paper plugin: the sniffling, the call, Mama's chase, the walking |
| `ext/` | A small Geyser extension, so Bedrock players see their own bodies |
| `models/` | The two bodies: every box, and the paint |
| `export.py` | Turns the models into the Java and Bedrock packs |

If you change how they look, your `tattletale-java.zip` will be different, so host your own and set `java-pack-url`.

## Lookalikes

If you think one of them looks like someone's work, please open an issue here. I'll credit the artist and
reach out to ask their permission.

## Credits

Designed by nufegiyq, built with Claude Code.

## License

Free to use, change and share under the [MIT License](LICENSE), artwork included. Not affiliated with Mojang,
Microsoft, PaperMC or GeyserMC, whose work they run on.
