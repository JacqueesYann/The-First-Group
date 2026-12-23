# H2 / MySQL 负载压测对比

| 项目 | 内容 |
|---|---|
| 时间 | 2026-12-21 |
| 脚本 | `tools/load-test.py`（同一份脚本、同一组参数） |
| 应用包 | `target/xuejitai-backend-1.2.0.jar`（JDK 17，Java 8 目标；本次数据为当时版本所测，复跑请用当前 `1.5.0`） |
| H2 | 2.1.214 文件库，`MODE=MySQL`，`AUTO_SERVER=TRUE`，隔离数据目录 |
| MySQL | 8.4.11 隔离实例，随机初始化数据目录，`db/mysql/01-schema.sql` + `02-seed.sql` |
| 场景 | 2000 名学生 / 2000 行 CSV 导入 / 200 并发同版本保存 |

> 两组数据在同一台机器、同一脚本、同一参数下各跑一次，均使用独立样本库，不接触真实业务数据。结果不是长期性能基线。

## 1. 对比数据

| 指标 | H2 文件库 | MySQL 8.4 | 说明 |
|---|---:|---:|---|
| 并行创建 2000 名学生及账号（8 workers） | 7.15 s | 8.42 s | MySQL 约慢 18% |
| 开设批次并加入 2000 名成员 | 0.11 s | 0.41 s | MySQL 需真实事务与磁盘写入 |
| 2000 行 CSV 导入耗时 | 0.29 s | 1.22 s | MySQL 约慢 4.2 倍 |
| CSV 导入吞吐 | 6991 行/s | 1639 行/s | 均完成 2000 行，`imported=2000`、`changed=2000` |
| 200 并发保存总耗时 | 0.53 s | 0.49 s | 两者接近 |
| 200 并发保存吞吐 | 380 请求/s | 408 请求/s | MySQL 未出现明显劣势 |
| 200 并发结果 | 1×200 / 199×409 / 0 其他 | 1×200 / 199×409 / 0 其他 | 两种数据库下均无后写覆盖 |
| 导入后版本 | 0 → 1 | 0 → 1 | 版本语义一致 |

## 2. 结论

1. **一致性优先的机制在两种数据库下表现一致**：并发保存均只有一个请求成功，其余返回 `VERSION_CONFLICT`，证明乐观锁条件更新不依赖具体数据库。
2. **批量写入 MySQL 明显慢于 H2**：CSV 导入差距最大（约 4.2 倍），主要来自真实事务、网络往返与磁盘持久化；对于 2000 行以内课程级数据，1.22 s 仍在可接受范围。
3. **短事务并发保存差异不大**：200 个并发请求主要消耗在版本校验与冲突拒绝，MySQL 与 H2 吞吐接近。
4. **建号阶段受 PBKDF2 哈希影响较大**：两种数据库都约 7–8 s，说明瓶颈在口令哈希计算而非数据库写入。

## 3. 复跑命令

```powershell
# H2
python tools/load-test.py http://127.0.0.1:18094 --jar target/xuejitai-backend-1.5.0.jar --h2-jar <H2驱动.jar> --db-dir target/lt-h2 --port 18094 --fresh --report target/load-test-h2-report.md

# MySQL（把路径换成实际 MySQL 安装目录）
python tools/load-test.py http://127.0.0.1:18093 --jar target/xuejitai-backend-1.5.0.jar --mysql-bin D:\dev\mysql-8.4.11\bin --db-dir target/mysql-lt --port 18093 --db-port 3307 --fresh
```

原始输出分别见 `target/load-test-h2-report.md` 与 `target/load-test-mysql-report.md`（由脚本生成，不入库）。

## 4. 边界

- 单实例、单机、单次运行；未做多实例共同写入同一批量的压测。
- MySQL 使用 root 账号与 `useSSL=false`，仅用于隔离验证；生产需按 `docs/deployment.md` 使用最小权限账号与 TLS。
- 200 并发使用同一版本号，验证的是冲突路径；不同批次之间不互锁，未测其吞吐上限。
