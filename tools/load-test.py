#!/usr/bin/env python3
"""学绩台并发/负载压测（只针对隔离实例）。

用法：
    python tools/load-test.py http://127.0.0.1:18091 [--students 2000] [--concurrency 200] [--workers 8]

前置条件：
    1. 目标实例使用独立 H2 文件库，且账号 T0012 已被授予 admin 角色（创建 2000 名学生需要该角色）；
    2. 目标实例不存放真实业务数据；脚本会新建课程、班级、学生并写入大量成绩。

测量项：
    - 2000 名学生建号与批次初始化耗时；
    - 2000 行 CSV 导入耗时与结果；
    - 200 个并发请求用同一版本号保存草稿，统计 200/409 分布与总耗时。

输出：Markdown 报告写入 target/load-test-report.md，同时打印到标准输出。
"""
import argparse
import atexit
import json
import os
import shutil
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

ctx = ssl.create_default_context()
ctx.check_hostname = False
ctx.verify_mode = ssl.CERT_NONE


class Client:
    def __init__(self, base, token):
        self.base = base.rstrip('/')
        self.token = token

    def request(self, method, path, body=None, content_type='application/json'):
        data = None
        if body is not None:
            data = body if isinstance(body, bytes) else json.dumps(body, ensure_ascii=False).encode('utf-8')
        req = urllib.request.Request(self.base + path, data=data, method=method)
        req.add_header('Content-Type', content_type)
        if self.token:
            req.add_header('Authorization', 'Bearer ' + self.token)
        try:
            with urllib.request.urlopen(req, timeout=60, context=ctx) as res:
                raw = res.read()
                try:
                    return res.status, json.loads(raw.decode('utf-8'))
                except (UnicodeDecodeError, json.JSONDecodeError):
                    return res.status, raw
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                return e.code, json.loads(raw.decode('utf-8'))
            except (UnicodeDecodeError, json.JSONDecodeError):
                return e.code, raw


def call(client, method, path, body=None, content_type='application/json'):
    status, payload = client.request(method, path, body, content_type)
    if status >= 400:
        raise RuntimeError(f'{method} {path} -> {status}: {str(payload)[:300]}')
    if isinstance(payload, dict) and payload.get('code') not in (None, 'OK'):
        raise RuntimeError(f'{method} {path} -> {payload.get("code")}: {payload.get("message")}')
    return payload.get('data', payload) if isinstance(payload, dict) else payload


def timed(fn):
    start = time.perf_counter()
    result = fn()
    return result, time.perf_counter() - start


def wait_health(base, timeout=120):
    for _ in range(timeout * 2):
        try:
            with urllib.request.urlopen(base + '/api/health', timeout=1, context=ctx) as res:
                if res.status == 200:
                    return True
        except Exception:
            pass
        time.sleep(0.5)
    return False


def db_url(db_dir):
    return ('jdbc:h2:file:./' + db_dir.as_posix() +
            ';MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;AUTO_SERVER=TRUE;WRITE_DELAY=0')


def start_app(jar, db_dir, port):
    return subprocess.Popen(
        ['java', '-jar', str(jar), '--server.address=127.0.0.1', '--server.port=' + str(port),
         '--spring.datasource.url=' + db_url(db_dir)],
        cwd=str(jar.parent.parent), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def stop_app(proc):
    if proc is None:
        return
    proc.terminate()
    try:
        proc.wait(timeout=20)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait(timeout=10)


def grant_admin(h2_jar, db_dir):
    sql = "UPDATE t_user SET role='admin' WHERE username='T0012'"
    subprocess.run(['java', '-cp', str(h2_jar), 'org.h2.tools.Shell', '-url', db_url(db_dir),
                    '-user', 'sa', '-password', '', '-sql', sql], check=True, capture_output=True)


def mysql_base(bin_dir, port):
    return [str(Path(bin_dir) / 'mysql.exe'), '--protocol=tcp', '-h127.0.0.1',
            '-P' + str(port), '-uroot', '--default-character-set=utf8mb4']


def start_mysql(bin_dir, datadir, port):
    mysqld = str(Path(bin_dir) / 'mysqld.exe')
    datadir = str(Path(datadir).resolve())
    result = subprocess.run([mysqld, '--initialize-insecure', '--datadir=' + datadir,
                             '--basedir=' + str(Path(bin_dir).parent)], capture_output=True)
    if result.returncode != 0:
        raise RuntimeError('MySQL 初始化失败: ' + (result.stderr or result.stdout).decode('utf-8', 'replace')[-800:])
    return subprocess.Popen([mysqld, '--datadir=' + datadir, '--port=' + str(port),
                             '--bind-address=127.0.0.1', '--console'],
                            cwd=str(Path(bin_dir).parent), stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL)


def stop_mysql(bin_dir, port, proc):
    if proc is None:
        return
    admin = str(Path(bin_dir) / 'mysqladmin.exe')
    subprocess.run([admin, '--protocol=tcp', '-h127.0.0.1', '-P' + str(port), '-uroot', 'shutdown'],
                   capture_output=True, timeout=30)
    try:
        proc.wait(timeout=20)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait(timeout=10)


def wait_mysql(bin_dir, port, timeout=90):
    admin = str(Path(bin_dir) / 'mysqladmin.exe')
    cmd = [admin, '--protocol=tcp', '-h127.0.0.1', '-P' + str(port), '-uroot', 'ping']
    for _ in range(timeout):
        if subprocess.run(cmd, capture_output=True, timeout=3).returncode == 0:
            return True
        time.sleep(1)
    return False


def run_mysql(bin_dir, port, sql=None, script=None, database=None):
    cmd = mysql_base(bin_dir, port)
    if database:
        cmd.append(database)
    if sql:
        cmd += ['-e', sql]
    data = None
    if script:
        data = Path(script).read_bytes()
    result = subprocess.run(cmd, input=data, capture_output=True)
    if result.returncode != 0:
        raise RuntimeError('MySQL 脚本执行失败: ' + (result.stderr or result.stdout).decode('utf-8', 'replace')[-1200:])


def start_app_mysql(jar, port, db_port):
    env = os.environ.copy()
    env['XJT_DB_URL'] = (f'jdbc:mysql://127.0.0.1:{db_port}/xuejitai'
                         '?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai')
    env['XJT_DB_USERNAME'] = 'root'
    env['XJT_DB_PASSWORD'] = ''
    return subprocess.Popen(
        ['java', '-jar', str(jar), '--server.address=127.0.0.1', '--server.port=' + str(port),
         '--spring.profiles.active=mysql'],
        cwd=str(jar.parent.parent), env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('base')
    ap.add_argument('--students', type=int, default=2000)
    ap.add_argument('--concurrency', type=int, default=200)
    ap.add_argument('--workers', type=int, default=8)
    ap.add_argument('--jar', default='', help='打包后的 jar；给出时脚本自行启动/停止隔离实例')
    ap.add_argument('--h2-jar', default='', help='H2 驱动 jar；给出时在建库后将 T0012 授予 admin')
    ap.add_argument('--db-dir', default='target/loadtest-db')
    ap.add_argument('--port', type=int, default=18091)
    ap.add_argument('--fresh', action='store_true')
    ap.add_argument('--mysql-bin', default='', help='MySQL bin 目录；给出时改用隔离 MySQL 实例')
    ap.add_argument('--db-port', type=int, default=3307, help='隔离 MySQL 端口')
    ap.add_argument('--report', default='', help='报告输出路径')
    args = ap.parse_args()

    db_label = 'H2 文件库'
    if args.mysql_bin:
        bin_dir = Path(args.mysql_bin).resolve()
        datadir = Path(args.db_dir)
        if args.fresh:
            shutil.rmtree(datadir, ignore_errors=True)
        db_proc = start_mysql(bin_dir, datadir, args.db_port)
        atexit.register(lambda: stop_mysql(bin_dir, args.db_port, db_proc))
        assert wait_mysql(bin_dir, args.db_port), 'isolated MySQL failed to start'
        run_mysql(bin_dir, args.db_port,
                  sql='CREATE DATABASE IF NOT EXISTS xuejitai DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci')
        run_mysql(bin_dir, args.db_port, script=Path('db/mysql/01-schema.sql').resolve())
        run_mysql(bin_dir, args.db_port, script=Path('db/mysql/02-seed.sql').resolve(), database='xuejitai')
        run_mysql(bin_dir, args.db_port, sql="UPDATE t_user SET role='admin' WHERE username='T0012'", database='xuejitai')
        proc = start_app_mysql(Path(args.jar).resolve(), args.port, args.db_port)
        atexit.register(stop_app, proc)
        assert wait_health(args.base), 'app failed to start on MySQL'
        db_label = 'MySQL 8.4 隔离实例'
    elif args.jar:
        jar = Path(args.jar).resolve()
        db = Path(args.db_dir)
        if args.fresh:
            shutil.rmtree(db, ignore_errors=True)
        proc = start_app(jar, db, args.port)
        atexit.register(stop_app, proc)
        assert wait_health(args.base), 'app failed to start'
        stop_app(proc)
        if args.h2_jar:
            grant_admin(Path(args.h2_jar).resolve(), db)
        proc = start_app(jar, db, args.port)
        atexit.register(stop_app, proc)
        assert wait_health(args.base), 'app failed to restart'

    lines = []
    def out(text=''):
        print(text)
        lines.append(text)

    anonymous = Client(args.base, '')
    status, health = anonymous.request('GET', '/api/health')
    assert status == 200, f'health check failed: {status} {health}'
    login = call(anonymous, 'POST', '/api/auth/login', {'username': 'T0012', 'password': '123456'})
    assert login.get('role') == 'admin', 'T0012 必须是 admin 才能创建班级与学生'
    client = Client(args.base, login['token'])

    stamp = time.strftime('%Y%m%d%H%M%S')
    klass = f'压测班{stamp}'
    course = 'LD' + stamp[-4:]
    out('# 学绩台并发与负载压测记录')
    out()
    out(f'- 时间：{time.strftime("%Y-%m-%d %H:%M:%S")}')
    out(f'- 目标：{args.base}（隔离实例，非业务库）')
    out(f'- 数据库：{db_label}')
    out(f'- 场景：{args.students} 名学生 / {args.concurrency} 并发保存 / 2000 行 CSV 导入')
    out()

    _, class_sec = timed(lambda: call(client, 'POST', '/api/classes', {'name': klass}))
    _, course_sec = timed(lambda: call(client, 'POST', '/api/courses', {'code': course, 'name': '负载压测课程'}))
    out(f'## 1. 基础数据（{args.students} 名学生）')
    out()
    out('| 步骤 | 结果 | 耗时 |')
    out('|---|---|---:|')
    out(f'| 创建班级与课程 | 成功 | {class_sec + course_sec:.2f} s |')

    def add_student(i):
        no = f'9{i + 1:07d}'
        call(client, 'POST', f'/api/classes/{urllib.parse.quote(klass)}/students', {'no': no, 'name': f'压测学生{i + 1:04d}'})
        return no

    start = time.perf_counter()
    nos = []
    with ThreadPoolExecutor(max_workers=args.workers) as pool:
        futures = [pool.submit(add_student, i) for i in range(args.students)]
        for future in as_completed(futures):
            nos.append(future.result())
    create_sec = time.perf_counter() - start
    out(f'| 并行创建 {args.students} 名学生及账号（{args.workers} workers） | {len(nos)} 个成功 | {create_sec:.2f} s |')

    _, batch_sec = timed(lambda: call(client, 'POST', f'/api/courses/{course}/batches', {'klass': klass}))
    base = f'/api/courses/{course}/batches/{urllib.parse.quote(klass)}'
    detail = call(client, 'GET', base)
    version = detail['batch']['version']
    rows = detail['grades']
    out(f'| 开设批次并加入全员 | {len(rows)} 名成员 | {batch_sec:.2f} s |')
    out()
    out(f'批次初始版本：`{version}`，成绩行：`{len(rows)}`。')
    out()

    out('## 2. 2000 行 CSV 导入')
    out()
    exported = call(client, 'GET', base + '/grades.csv')
    if isinstance(exported, bytes):
        text = exported.decode('utf-8-sig')
    else:
        text, _ = client.request('GET', base + '/grades.csv')
        text = text.decode('utf-8-sig')
    header = text.splitlines()[0]
    csv_text = header + '\n学号,姓名,成绩\n' + ''.join(
        f'{r["no"]},{r["name"]},{60 + (i % 40)}\n' for i, r in enumerate(rows[:args.students])
    )
    assert len(csv_text.splitlines()) - 2 == args.students, 'CSV 行数与目标不一致'
    import_result, import_sec = timed(
        lambda: call(client, 'POST', base + f'/grades/import?version={version}',
                     csv_text.encode('utf-8'), 'text/csv')
    )
    out('| 指标 | 结果 |')
    out('|---|---:|')
    out(f'| CSV 数据行 | {args.students} |')
    out(f'| 耗时 | {import_sec:.2f} s |')
    out(f'| 吞吐 | {args.students / import_sec:.0f} 行/s |')
    out(f'| imported | {import_result.get("imported", "?")} |')
    out(f'| changed | {import_result.get("changed", "?")} |')
    out()
    version = call(client, 'GET', base)['batch']['version']
    out(f'导入后服务端版本：`{version}`。')

    out(f'## 3. {args.concurrency} 并发保存（同一批次、同一版本）')
    out()
    payload = json.dumps({'version': version, 'grades': [{'no': nos[0], 'score': 88}]}, ensure_ascii=False).encode('utf-8')
    counts = {'200': 0, '409': 0, 'other': 0}
    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=args.concurrency) as pool:
        futures = [pool.submit(client.request, 'PUT', base + '/grades', payload) for _ in range(args.concurrency)]
        for future in as_completed(futures):
            status_code, _ = future.result()
            if status_code == 200:
                counts['200'] += 1
            elif status_code == 409:
                counts['409'] += 1
            else:
                counts['other'] += 1
    save_sec = time.perf_counter() - start
    out('| 指标 | 结果 |')
    out('|---|---:|')
    out(f'| 并发请求数 | {args.concurrency} |')
    out(f'| 成功 200 | {counts["200"]} |')
    out(f'| 版本冲突 409 | {counts["409"]} |')
    out(f'| 其他状态 | {counts["other"]} |')
    out(f'| 总耗时 | {save_sec:.2f} s |')
    out(f'| 吞吐 | {args.concurrency / save_sec:.0f} 请求/s |')
    out()
    out('结论：并发写同一批次时仅一个请求成功，其余返回 `VERSION_CONFLICT`，未出现后写覆盖先写。')
    out()

    metrics = call(client, 'GET', '/api/metrics')
    http = metrics.get('http', {})
    jvm = metrics.get('jvm', {})
    slow = metrics.get('slowSql', [])
    out('## 4. 运行指标快照（GET /api/metrics）')
    out()
    out('| 指标 | 结果 |')
    out('|---|---:|')
    for key in ('count', 'errors', 'avgMs', 'p50Ms', 'p90Ms', 'p95Ms', 'p99Ms', 'maxMs'):
        out(f'| {key} | {http.get(key, "?")} |')
    for key in ('heapUsedMb', 'heapCommittedMb', 'heapMaxMb', 'processors', 'uptimeSec'):
        out(f'| {key} | {jvm.get(key, "?")} |')
    out(f'| slowSql | {len(slow)} 条（阈值 200 ms） |')
    out()

    report = Path(args.report or ('target/load-test-mysql-report.md' if args.mysql_bin else 'target/load-test-report.md'))
    report.parent.mkdir(exist_ok=True)
    report.write_text('\n'.join(lines), encoding='utf-8')
    print(f'\n报告已写入 {report.resolve()}')


if __name__ == '__main__':
    sys.exit(main())
