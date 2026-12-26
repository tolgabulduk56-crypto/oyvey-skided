# Client TV

Place TVs that only you can see, and watch YouTube or any website on them.
Client-side Fabric mod for Minecraft Java **1.21.11**. It works on any server: nothing to install there, and nothing about the TVs is sent to it.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for 1.21.11.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api) and `clienttv-fabric-1.21.11-1.0.0.jar` in the `mods` folder.
3. Have Chrome, Edge or Brave on the computer. The mod uses it to play the videos, with a separate profile.

## Use

| Action | How |
| --- | --- |
| Place the first TV | **J**, aim at the floor, a wall or the air, then right-click |
| Change its size | Mouse wheel while placing, or **Smaller** / **Bigger** in the remote |
| Cancel | Left-click |
| Open the remote | Right-click the TV, or **J** |
| Watch something | Type a search or paste a link, then Enter |
| Use the page | Click, scroll and type on the picture in the remote |
| Add another TV | **New TV** in the remote |

**Full: on** stretches the video over the whole TV. Turn it off to see the page around it, for example to skip an advert or answer a cookie notice.

The sound follows your distance to the TV and Minecraft's *Master* and *Jukebox* volumes. TVs are remembered for each world, server and dimension, with their page and position in the video. They start turned off.

## Good to know

- Other players do not see your TVs, even with the mod.
- While a TV is on, a browser window exists outside of the screen and shows in the taskbar. Closing it turns the TV off.
- Services that protect their films, such as Netflix, usually give a black picture.

## Settings

`config/clienttv/config.json`, read when the game starts:

| Setting | Default | Role |
| --- | --- | --- |
| `browserPath` | empty | Browser to use instead of the one found automatically |
| `hideBrowserWindow` | `false` | No window at all. Some sites may refuse to play. |
| `pictureWidth`, `pictureHeight` | 1280, 720 | Up to 1920 x 1080 |
| `pictureQuality` | 80 | 1 to 100 |
| `soundRange` | 24 | Blocks at which the sound of a small TV fades out |
| `maxTvsOn` | 3 | TVs that can be on together |

## Build

Requires JDK 21.

```
./gradlew build                 # the mod, in build/libs/
./gradlew runClientGameTest     # checks inside the game
./gradlew prodClientGameTest    # the same checks with the final .jar
```

The checks connect to an official server without the mod. They need `CLIENTTV_TEST_SERVER`, the path of the official 1.21.11 server `.jar`, and `CLIENTTV_TEST_EULA=true` if you agree to the [Minecraft EULA](https://aka.ms/MinecraftEULA). They also accept `CLIENTTV_TEST_BROWSER`, the path of a browser.

## License

MIT. Not affiliated with Mojang, Microsoft or Google.
