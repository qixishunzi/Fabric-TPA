# Fabric-TPA

[中文](README_CN.md) | English

Fabric-TPA lets regular players use vanilla teleport syntax through `/tpa`.
Permissions for `/tp`, `/teleport` and other administrative commands stay unchanged.

Author: `Qixishunzi`

## Teleport examples

Type `/tpa` to open the Chinese help menu. Click an example to fill the chat
input, then edit it before sending.

Requests, results and shared home broadcasts show skin heads next to player
names and the label for “you”. Heads respect each player's hat layer setting.
Clients may show a default head when the skin is unavailable.

| Command | Effect | Approval required from |
| --- | --- | --- |
| `/tpa 100 64 -20` | Move yourself to coordinates | Nobody |
| `/tpa @s ~ ~5 ~ 90 0` | Move up five blocks and set rotation | Nobody |
| `/tpa Alex` | Go to Alex | Alex |
| `/tpa Alex @s` | Bring Alex to you | Alex |
| `/tpa Alex 100 64 -20` | Move Alex to coordinates | Alex |
| `/tpa Alex Steve` | Move Alex to Steve | Alex and Steve |
| `/tpa @a @s` | Bring everyone to you | All other online players |
| `/tpa @e[type=pig] ~ ~ ~` | Bring selected pigs to you | Other players riding those pigs |

Use `~`, `^`, rotation and `facing` as in vanilla. Turning to look at a player
with `/tpa @s ~ ~ ~ facing entity Alex eyes` needs no approval.
For names matching `home`, `set`, `accept`, `deny` or `cancel`, use an explicit
selector such as `/tpa @a[name=home,limit=1]`.

## Responding to requests

The arrow points from the teleport targets to their destination. Click
accept, deny or withdraw in chat, or hover over a button to see its command.

- `/tpa accept [id]` approves a request. Specify the ID if you have several.
- `/tpa deny [id]` rejects the entire request.
- `/tpa cancel [id]` withdraws your outgoing request. Each player can have one pending outgoing request.

Requests expire after 60 seconds. Everyone being moved or used as a destination
except the sender must agree. A disconnect cancels the request. Selectors
resolve once when the request is sent, so later arrivals are excluded.
Coordinates use the original command position and rotation. An entity
destination uses its position when the teleport runs.

**Server owners** should be aware that regular players can move non-player
entities, including villagers and animals, directly unless other players are
riding them. `@e` can affect many entities at once. Operators using `/tpa`
follow the same consent rules.

## Shared home

- `/tpa home` returns you to the shared home.
- `/tpa set home` saves your current location and requires owner-level command permission.

Teleport results and shared home broadcasts use Chinese messages with a
`[TPA]` prefix. Coordinates show up to two decimal places. Hover over them
to see the full coordinates and dimension ID. Home data stays in
`<world>/fabric_tpa/home.dat`.

## Requirements

- Minecraft 26.3
- Fabric Loader 0.20.0 or newer
- Fabric API (26.3 line, `0.169.0+26.3` for the development build)
- Java 25

## Build

```powershell
.\gradlew.bat build --no-daemon
```

## Notes

- This is a server-side mod and does not need to be installed on clients
- The shared home is stored in the world save folder
- Version compatibility should be checked from the current release information
