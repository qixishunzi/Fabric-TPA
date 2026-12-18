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
| `/tpa @a @s` | Invite others to you | Each player accepts individually |
| `/tpa @e[type=pig] ~ ~ ~` | Bring selected pigs to you | Other players riding those pigs |

Use `~`, `^`, rotation and `facing` as in vanilla. Turning to look at a player
with `/tpa @s ~ ~ ~ facing entity Alex eyes` needs no approval.
For names matching `home`, `set`, `accept`, `deny` or `cancel`, use an explicit
selector such as `/tpa @a[name=home,limit=1]`.

## Responding to requests

The arrow points from the teleport targets to their destination. Click
accept, deny or withdraw in chat, or hover over a button to see its command.

- `/tpa accept [id]` approves a request. Specify the ID if you have several.
- `/tpa deny [id]` declines only moves that need your approval.
- `/tpa cancel [id]` withdraws the unfinished moves in your request. Each player can have one pending outgoing request.

A group invitation uses one ID. With `/tpa @a @s`, each player travels as soon
as they accept. The sender is excluded from the invitation count. Declining,
disconnecting or timing out only cancels moves that need that player.
After 60 seconds or when the sender leaves, any unfinished moves are canceled.
Withdrawing an invitation never reverses completed teleports.

- `/tpa @a 100 64 -20` moves the sender immediately and others as they accept.
- `/tpa @a Steve` needs Steve's approval as the destination. Steve accepts once
  for this invitation. Players who already agreed travel then, and others can
  still accept later. If Steve declines or leaves, all remaining moves are canceled.
- Moving a vehicle requires approval from all other players riding it.
  Passengers are checked again before teleporting.

Selectors resolve once when the request is sent, so later arrivals are excluded.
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

- Minecraft 26.4
- Fabric Loader 0.20.0 or newer
- Fabric API (26.4 line, `0.169.4+26.4` for the development build)
- Java 25

## Build

```powershell
.\gradlew.bat build --no-daemon
```

## Notes

- This is a server-side mod and does not need to be installed on clients
- The shared home is stored in the world save folder
- Version compatibility should be checked from the current release information
