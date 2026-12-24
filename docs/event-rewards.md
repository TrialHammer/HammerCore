# 活动奖励

玩家登录约 60 个游戏刻后，插件按 UUID 检查名单。每份奖励为 8 颗 ItemEdit 的「幸运星（代币）」，多份资格独立结算。背包放不下整份时，整理空间后用 `/hammercore rewards` 补领，或等下次登录重试。玩家默认拥有 `hammercore.rewards`。

## 配置与核验

| 项目 | 管理员操作 |
| --- | --- |
| 名单 | 按 [EventRewards.java](../src/main/java/ink/ziip/hammer/hammercore/feature/rewards/EventRewards.java) 中的活动标识和文件名规则，在 `plugins/HammerCore/` 放置对应 TXT，每行一个标准小写 UUID，不能重复或留空行 |
| 物品 | 在 ItemEdit 服务端存储中核对模板名称与物品内容 |
| 称号 | 对附带称号的活动，配置 LuckPerms 和 DeluxeTags，核对授权节点后用 `/tags` 查看 |
| 重载 | 替换名单后运行 `/hammercore reload`，检查加载日志和无效 UUID 报错。名单缺失或任一行无效时，对应活动停用 |

## 发放与恢复

`EventRewards` 先在背包副本中模拟放入整份代币，成功后更新背包并在玩家持久数据中写入领取标记。称号单独通过 LuckPerms 保存，背包空间不足不影响授权。

排查漏发时先核对 UUID、模板和授权日志，再重试领取。回档时同时核对背包、领取标记和权限数据，避免重复发放。
