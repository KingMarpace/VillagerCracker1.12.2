# Villager RNG Manipulator

Minecraft mod for 1.12.2 (Forge). It cracks a villager's random generator from the pitch of its sounds when you place the payment, then trades on the exact tick required to get whatever trade you put in the program. 

**It is very important that the villager you use isn't close to any other mobs and is over 80 blocks from the nearest village, and only use this contraption at daytime and clear weather or in the end/nether. The villager must also be in  a 1x1 box to prevent it from pathfinding. Otherwise the villager makes different RNG calls that the program doesn't expect yet and it won't work. Also do not click off of your game window, as it might miss the timings then.**

## Features

- Top-right "RNG Crack" button on the villager trade screen opens a crack GUI.
- Shows next-level trade shapes with configurable prices and enchantments.
- "Crack and Get" button cracks for all configured trades in the batch.
- Works in singleplayer, LAN, and remote multiplayer. It does need tick perfect timing so an unstable connection/high ping to the server probably breaks the program.
- The mod doesn't hook into trade generation or whatever, it fully cracks the RNG even in singleplayer (so it isn't cheating)

## Build

1. Install JDK 8.
2. Run `./gradlew build` (or `gradlew.bat build` on Windows).
3. The jar is in `build/libs/`.

## Credits

- Original Spanish mod: "Villager RNG" by pwilzi and Daniela___ (Minecraft 1.7.10). 
- This whole "villager sound pitch" thing was not at all invented by me, I heard of it via a video by Dani: https://www.youtube.com/watch?v=Qd25w4KB9Vc
- This port was fully coded by AI. I did do my own testing, but no guarantees.

## How it works

This mod clicks a tradable item into the villager GUI 20 times, hears the villager trade sound, which is sent in a packet with the precise pitch it has. This series of pitches is compared against the entity RNG and code path that should have created it and a lattice program is applied to reverse the RNG. Now the program will wait until the exact game tick (gt) when the villager has advanced its internal RNG sufficiently to get whatever trade you selected. If it would take over 30 minutes of waiting to get the desired trade the program exits early. You can just reload the villager to reload chances (if it says you need to wait 15 minutes, after reloading the villager its RNG is reset completely so after cracking the RNG again it may turn into 5 minutes).

If none of the above paragraph made sense to you: To go into more detail I'd need to explain RNG I think, that stands for Random Number Generator, the way it is implemented for Minecraft villagers is using a Linear Congruential Generator. That means that random numbers used by villagers aren't fully random, because there is a hidden number inside the RNG. This number gets advanced whenever a new random number is requested. If you can observe a sufficient amount of these 'output' random numbers you can calculate that hidden internal number. Once you have that hidden internal number, the requested numbers it'll generate next are fully predictable, so the program knows that if it waits for some game tick x and trades then the villager will generate the desired trades. For all this you do need to know how the program works internally, but for Minecraft that is no problem as the mapped source code is available. 

For more info on RNG cracking in minecraft I highly recommend a video series that player xcom6000 made a while ago (RNG Manipulation and You), that's pretty much where I got this stuff from. Those videos are included in this playlist I found on youtube, which contains more minecraft RNG videos: https://youtube.com/playlist?list=PL_-37SNkklbJGUalfrO7bkkOjB3DU_MHg&si=Pi7ZseGQGbGawOVY 

## Is it cheating?

This is a difficult question to answer because it isn't an objective question. Some people would consider any modification of either client or server cheating and not "true vanilla" gameplay. What's most important is that you have fun in whichever way you play the game. For what it's worth, my opinion and that of many others is that *as long as what you're doing is possible on a vanilla server, it is legit*. This modification only modifies the client so it also works on vanilla servers. Technically you could do this exact same method by building some elaborate program that converts game sounds to mp3, listens to the mp3s, finds what the pitch was, uses precise timing to click buttons on your screen and it wouldn't require a mod. If you're interested in such a thing, because you think this is too cheaty, I highly recommend a video of mine which shows a fully vanilla setup to crack and manipulate villagers RNG to get whatever trade you want: https://www.youtube.com/watch?v=F0etFYGDFiY This does require a large ingame build and a program outside the game to put your measurements into and convert them to how you should manipulate the villagers RNG.

## Improvements 

I think this program could be improved by including automatic RNG advancing. This would require clicking in the gui additional times to advance the villagers RNG, this would make it so that you wouldn't have to wait as long as you sometimes have to with the current program.