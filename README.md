# PvPStaff 1.0.0

Standalone staff rank and permission management plugin for Paper 1.21.11.

## Requirements
- Paper 1.21.11
- Java 21
- Maven 3.9+ to build

## Build
From this folder run:

```bash
mvn clean package
```

The plugin JAR will be created at `target/PvPStaff-1.0.0.jar`.

## Install
1. Build the JAR.
2. Put `PvPStaff-1.0.0.jar` into the server's `plugins` folder.
3. Start the server once to generate `plugins/PvPStaff/config.yml`.
4. Edit `rank-permissions` to match the command nodes used by your installed moderation, vanish, teleport and inventory plugins.
5. Restart the server or run `/staffreload`.

## Commands
- `/staff` - help and your rank
- `/staffrank <player>` - check an online player's rank
- `/staffrank set <player> <rank>` - assign a rank (Manager/Owner only)
- `/staffrank remove <player>` - remove a rank (Manager/Owner only)
- `/staffchat` or `/sc` - toggle staff chat
- `/staffchat <message>` - send one staff-chat message
- `/stafflist` - list online staff
- `/staffreload` - reload config and permissions (console/OP by default)

Rank aliases accepted: `JrModerator`, `Jr Moderator`, `SrModerator`, `Sr Moderator`.

## Rank inheritance
Helper < Jr Moderator < Sr Moderator < Admin < Manager < Owner.
A higher rank receives the configured permission nodes for every lower rank automatically.

## Important integration notes
PvPStaff is a standalone permission provider; it does not implement punishment, vanish, freeze, teleport, inventory-view, ticket or report commands itself. It grants the permission nodes configured in `config.yml` to ranked players. The relevant command/plugin must be installed, and its permission node must match your plugin's documentation.

The sample config includes common LiteBans and EssentialsX nodes as examples. Change them if your server uses different plugins. For custom staff features, use the `pvpstaff.*` nodes as integration hooks.

For reliable permission enforcement, do not give moderators or admins server operator status. OP bypasses many Bukkit permission checks and defeats rank restrictions. Console always has full control.

## Data
Staff UUID-to-rank assignments are stored in `plugins/PvPStaff/config.yml`.


## Build the JAR automatically on GitHub
This source ZIP includes a GitHub Actions workflow at `.github/workflows/build.yml`.
1. Create a new GitHub repository.
2. Upload/extract all files from this project into the repository (keep the `.github` folder).
3. Open the repository's **Actions** tab.
4. Select **Build PvPStaff JAR**, then choose **Run workflow** (or push to `main`/`master`).
5. When the run completes, open it and download the **PvPStaff-JAR** artifact.
6. Extract the downloaded artifact ZIP to get `PvPStaff-1.0.0.jar`.

The workflow compiles with Java 21 and Maven. A successful GitHub Actions run is required before the JAR is available.
