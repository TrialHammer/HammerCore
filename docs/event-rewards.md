# Event rewards

About 60 ticks after login, HammerCore looks up the player’s UUID. Each qualifying event grants eight ItemEdit tokens named `幸运星（代币）`. If the whole set cannot fit, clear space and use `/hammercore rewards` or wait until the next login. Everyone gets `hammercore.rewards` by default.

## Set up an event

1. Follow the IDs and filenames in [EventRewards.java](../src/main/java/ink/ziip/hammer/hammercore/feature/rewards/EventRewards.java). Place each TXT list in `plugins/HammerCore/` with one canonical lowercase UUID per line. Omit duplicates and blank lines.
2. Inspect the template name and item contents in ItemEdit server storage.
3. For titles, set up LuckPerms and DeluxeTags. Review permission nodes and use `/tags`.
4. Run `/hammercore reload` and inspect the log. A missing list or any invalid line disables that event.

`EventRewards` tests the entire grant on a copy of the inventory before updating it and recording a persistent claim. LuckPerms grants titles separately even when the inventory is full. Before retrying, compare the UUID, template and grant log. During rollback, reconcile inventory, claim flags and permissions together to prevent duplicates.
