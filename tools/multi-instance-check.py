#!/usr/bin/env python3
"""多实例共享限流一致性验证（只针对隔离实例）。

启动两个 Spring Boot 进程，使用同一个 H2 文件库（AUTO_SERVER=TRUE），验证：
1. 已存在账号：在实例 A 失败 3 次、实例 B 失败 2 次，两个实例都返回 429；
2. 不存在的登录名：在实例 A 失败 3 次、实例 B 失败 2 次，两个实例都返回 429；
3. 数据库清零后，两个实例都可以正常登录。

用法：
    python tools/multi-instance-check.py --jar target/xuejitai-backend-1.2.0.jar \
        --h2-jar <H2驱动.jar> --db-dir target/multi-lt --port-a 18101 --port-b 18102 --fresh
"""
import argparse
import atexit
import json
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path


def login(base, username, password):
    body = json.dumps({'username': username, 'password': password}).encode('utf-8')
    req = urllib.request.Request(base + '/api/auth/login', data=body, method='POST')
    req.add_header('Content-Type', 'application/json')
    try:
        with urllib.request.urlopen(req, timeout=5) as res:
            return res.status, json.loads(res.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode('utf-8'))


def wait_health(base, timeout=90):
    for _ in range(timeout * 2):
        try:
            with urllib.request.urlopen(base + '/api/health', timeout=1) as res:
                if res.status == 200:
                    return True
        except Exception:
            pass
        time.sleep(0.5)
    return False


def h2_url(db_dir):
    return ('jdbc:h2:file:./' + db_dir.as_posix() +
            ';MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;AUTO_SERVER=TRUE;WRITE_DELAY=0')


def start_app(jar, db_dir, port):
    return subprocess.Popen(
        ['java', '-jar', str(jar), '--server.address=127.0.0.1', '--server.port=' + str(port),
         '--spring.datasource.url=' + h2_url(db_dir)],
        cwd=str(jar.parent.parent), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def stop(proc):
    if proc is None:
        return
    proc.terminate()
    try:
        proc.wait(timeout=20)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait(timeout=10)


def sql(h2_jar, db_dir, statement):
    subprocess.run(['java', '-cp', str(h2_jar), 'org.h2.tools.Shell', '-url', h2_url(db_dir),
                    '-user', 'sa', '-password', '', '-sql', statement], check=True, capture_output=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--jar', required=True)
    ap.add_argument('--h2-jar', required=True)
    ap.add_argument('--db-dir', default='target/multi-lt')
    ap.add_argument('--port-a', type=int, default=18101)
    ap.add_argument('--port-b', type=int, default=18102)
    ap.add_argument('--fresh', action='store_true')
    args = ap.parse_args()

    jar = Path(args.jar).resolve()
    h2_jar = Path(args.h2_jar).resolve()
    db = Path(args.db_dir)
    if args.fresh:
        shutil.rmtree(db, ignore_errors=True)
    db.parent.mkdir(parents=True, exist_ok=True)

    a = start_app(jar, db, args.port_a)
    atexit.register(stop, a)
    assert wait_health(f'http://127.0.0.1:{args.port_a}'), 'instance A failed to start'
    stop(a)
    b = None
    try:
        a = start_app(jar, db, args.port_a)
        b = start_app(jar, db, args.port_b)
        atexit.register(stop, a)
        atexit.register(stop, b)
        assert wait_health(f'http://127.0.0.1:{args.port_a}'), 'instance A failed to restart'
        assert wait_health(f'http://127.0.0.1:{args.port_b}'), 'instance B failed to start'
        base_a = f'http://127.0.0.1:{args.port_a}'
        base_b = f'http://127.0.0.1:{args.port_b}'

        lines = []
        def out(text=''):
            print(text)
            lines.append(text)

        out('# 学绩台多实例共享限流一致性验证')
        out()
        out(f'- 时间：{time.strftime("%Y-%m-%d %H:%M:%S")}')
        out(f'- 实例：A `{base_a}`、B `{base_b}`，共享同一 H2 文件库')
        out()

        out('## 1. 已存在账号 T0012')
        out()
        for i in range(3):
            status, _ = login(base_a, 'T0012', 'bad')
            assert status == 401, (i, status)
        for i in range(2):
            status, _ = login(base_b, 'T0012', 'bad')
            assert status == 401, (i, status)
        lock_a = login(base_a, 'T0012', '123456')
        lock_b = login(base_b, 'T0012', '123456')
        assert lock_a[0] == 429 and lock_b[0] == 429, (lock_a, lock_b)
        out(f'- A 失败 3 次 + B 失败 2 次后，A 正确口令返回 {lock_a[0]} `{lock_a[1]["code"]}`')
        out(f'- B 正确口令返回 {lock_b[0]} `{lock_b[1]["code"]}`')
        out('- 结论：已存在账号的锁定状态在两实例间共享。')
        out()

        out('## 2. 不存在的登录名 ghost_multi')
        out()
        for i in range(3):
            status, _ = login(base_a, 'ghost_multi', 'bad')
            assert status == 401, (i, status)
        for i in range(2):
            status, _ = login(base_b, 'ghost_multi', 'bad')
            assert status == 401, (i, status)
        ghost_a = login(base_a, 'ghost_multi', 'bad')
        ghost_b = login(base_b, 'ghost_multi', 'bad')
        assert ghost_a[0] == 429 and ghost_b[0] == 429, (ghost_a, ghost_b)
        out(f'- A 失败 3 次 + B 失败 2 次后，A 返回 {ghost_a[0]} `{ghost_a[1]["code"]}`')
        out(f'- B 返回 {ghost_b[0]} `{ghost_b[1]["code"]}`')
        out('- 结论：未知账号的限流计数通过 `t_login_attempt` 表共享，不再依赖进程内状态。')
        out()

        sql(h2_jar, db, "UPDATE t_user SET failed_attempts=0, locked_until=NULL WHERE username='T0012'")
        sql(h2_jar, db, "DELETE FROM t_login_attempt WHERE username='ghost_multi'")
        ok_a = login(base_a, 'T0012', '123456')
        ok_b = login(base_b, 'T0012', '123456')
        assert ok_a[0] == 200 and ok_b[0] == 200, (ok_a, ok_b)
        out('## 3. 清零后恢复')
        out()
        out(f'- 数据库清零后 A 登录 {ok_a[0]}，B 登录 {ok_b[0]}，两实例均可正常登录。')
        out()
        out('结论：多实例部署下，已存在账号与不存在账号的登录限流状态都来自共享数据库，无进程内状态差异。')

        report = Path('target/multi-instance-report.md')
        report.parent.mkdir(exist_ok=True)
        report.write_text('\n'.join(lines), encoding='utf-8')
        print(f'\n报告已写入 {report.resolve()}')
    finally:
        stop(b)
        stop(a)


if __name__ == '__main__':
    sys.exit(main())
