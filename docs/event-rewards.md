# Innova 活动奖励

登录约 3 秒后，HammerCore 尝试将奖励放进背包。每份奖励为 ItemEdit 的 `幸运星（代币）` 8 颗。两个活动独立计算。已领取的部分不会重发。空间不足时，玩家可以整理背包后用 `/hammercore rewards` 补领，或者等下次登录自动重试。

鱼来称号独立于背包发放。HammerCore 通过 LuckPerms 保存 `deluxetags.tag.activity_koikoi`，玩家可用 `/tags` 自行佩戴。DeluxeTags 中对应 `activity_koikoi`，Nexo 中对应 `tag_activity_koikoi`（U+ED7B，高度 10，上移 9）。使用 `hammerimage:chat/tag/activity/koikoi_tag.png`。

## 名单

在 HammerCore 仓库中运行下列命令可从指定的历史快照重建两份 UUID 名单与核对表。只将 TXT 放到 Innova 的 `plugins/HammerCore/`，不随 JAR 分发个人数据。

```bash
python3 scripts/event_rewards.py /workspace/tmp/koikoi/koikoi_database.db /servers/lavender/logs /tmp/koikoi
```

| 文件 | 筛选条件（北京时间） | 人数 |
| --- | --- | ---: |
| `koikoi-2026.txt` | 从 2026-11-13 20:00 起，Plan 累计在线超过 7,200,000 毫秒，含挂机 | 111 |
| `lavender-2026.txt` | 2026-12-18 20:00 至 12-19 23:00 有成功进服记录 | 26 |

19 人同时入选。每行一个 UUID，按 Innova 的离线 UUID 精确匹配，无须预先在 Innova 创建账号。替换名单后可以运行 `/hammercore reload`，新安装 JAR 和字形需正常重启。名单不存在时，对应活动关闭。

## 验收与恢复

启动日志应显示 `koikoi rewards enabled for 111 players` 与 `lavender rewards enabled for 26 players`。检查 DeluxeTags 已加载称号，Nexo 资源包已生成并发送。发放记录可在日志中搜索 `stars x8 delivered` 和 `Koikoi tag granted`。若看到 `pending for`，检查对应插件及物品配置，修复后可补领。

玩家数据的 `hammercore:koikoi_2026_stars`、`hammercore:lavender_2026_stars` 和 `hammercore:koikoi_2026_tag` 分别保存三项完成标记。重建名单不清除标记。若整份玩家存档被回滚，需对照日志复核领取情况。
