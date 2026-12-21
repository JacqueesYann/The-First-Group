# 学绩台多实例共享限流一致性验证

| 项目 | 内容 |
|---|---|
| 时间 | 2026-12-21 14:32:18 |
| 脚本 | `tools/multi-instance-check.py` |
| 实例 | A `127.0.0.1:18101`、B `127.0.0.1:18102` |
| 数据 | 两个进程共享同一 H2 文件库（`AUTO_SERVER=TRUE`），隔离样本库 |
| 复跑 | `python tools/multi-instance-check.py --jar target/xuejitai-backend-1.2.0.jar --h2-jar <H2驱动.jar> --db-dir target/multi-lt --fresh` |

## 1. 已存在账号 T0012

- 实例 A 连续失败 3 次、实例 B 连续失败 2 次（均返回 401）。
- 实例 A 用正确口令登录：429 `TOO_MANY_ATTEMPTS`。
- 实例 B 用正确口令登录：429 `TOO_MANY_ATTEMPTS`。
- 结论：已存在账号的锁定状态在两实例间共享（`t_user.failed_attempts / locked_until`，原子递增）。

## 2. 不存在的登录名 ghost_multi

- 实例 A 连续失败 3 次、实例 B 连续失败 2 次（均返回 401）。
- 实例 A 再次尝试：429 `TOO_MANY_ATTEMPTS`。
- 实例 B 再次尝试：429 `TOO_MANY_ATTEMPTS`。
- 结论：未知账号的限流计数通过 `t_login_attempt` 表共享，不再依赖进程内 `ConcurrentHashMap`。

## 3. 清零后恢复

- 通过 H2 Shell 清除 `t_user` 锁定字段与 `t_login_attempt` 记录后，A、B 用正确口令均返回 200。
- 管理员解锁接口 `POST /api/admin/users/{username}/unlock` 走同一份数据库状态，效果一致。

## 4. 边界

- 验证的是 H2 文件库多进程共享；MySQL 多实例共享需要以相同脚本改连接串后在隔离 MySQL 上复跑。
- 只验证登录限流状态一致性，未验证多实例同时写同一成绩批次的冲突行为（该能力由 `ConcurrencyTest` 与负载压测覆盖）。
- 单次运行，作为可复测证据而非长期基线。
