#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
后端接口自测（按 docs/api-contract.md 逐条打）。

用法：python tools/api-smoke-test.py [base_url] [--production]
默认 base_url = http://127.0.0.1:8090

注意：会修改数据（新增/删除班级、改成绩、确认批次），请在初始化过的库上跑，
或跑完删掉 data/ 目录重新启动。
"""
import argparse
import json
import sys
import urllib.error
import urllib.parse
import urllib.request

parser = argparse.ArgumentParser(description='对已初始化的隔离样本库运行 API 冒烟测试')
parser.add_argument('base_url', nargs='?', default='http://127.0.0.1:8090')
parser.add_argument('--production', action='store_true', help='验证 prod 配置下的接口行为')
args = parser.parse_args()
BASE = args.base_url.rstrip('/')
PASS, FAIL = [], []


def q(seg):
    """路径里的中文要编码，否则 urllib 会直接把原始字节塞进请求行"""
    return urllib.parse.quote(str(seg), safe='')


def call(method, path, body=None, token=None, headers=None):
    url = BASE + path
    data = json.dumps(body).encode('utf-8') if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return resp.status, json.loads(resp.read().decode('utf-8'))
    except urllib.error.HTTPError as e:
        raw = e.read().decode('utf-8')
        try:
            return e.code, json.loads(raw)
        except ValueError:
            return e.code, {'raw': raw}
    except Exception as e:  # 连接问题
        return 0, {'raw': str(e)}


def check(name, cond, detail=''):
    (PASS if cond else FAIL).append(name)
    print(('PASS ' if cond else 'FAIL ') + name + (' | ' + str(detail) if detail else ''))


def main():
    # ---------- 认证 ----------
    s, r = call('POST', '/api/auth/login', {'username': 'T0012', 'password': '123456'})
    check('教师登录 200/OK', s == 200 and r['code'] == 'OK', r.get('code'))
    teacher = r.get('data', {}).get('token')
    admin = r.get('data', {}).get('role') == 'admin'
    check('登录角色为教师或管理员', admin or r.get('data', {}).get('role') == 'teacher')
    check('登录响应不泄露 password', 'password' not in r.get('data', {}))

    s, r = call('POST', '/api/auth/login', {'username': '20230101', 'password': '123456'})
    student = r.get('data', {}).get('token')
    check('学生登录 200', s == 200 and r.get('data', {}).get('role') == 'student')

    s, r = call('POST', '/api/auth/login', {'username': 'T0012', 'password': 'bad'})
    check('口令错误 401/INVALID_CREDENTIALS', s == 401 and r['code'] == 'INVALID_CREDENTIALS', r['code'])

    s, r = call('POST', '/api/auth/login', {'username': 'NOT_EXIST', 'password': '123456'})
    check('账号不存在 401/INVALID_CREDENTIALS', s == 401 and r['code'] == 'INVALID_CREDENTIALS', r.get('code'))

    s, r = call('POST', '/api/auth/login', {'username': '20230110', 'password': '123456'})
    check('停用账号 401/ACCOUNT_DISABLED', s == 401 and r['code'] == 'ACCOUNT_DISABLED', r['code'])

    s, r = call('POST', '/api/auth/login', {'username': '', 'password': ''})
    check('缺字段 400/BAD_REQUEST', s == 400 and r['code'] == 'BAD_REQUEST', r['code'])

    s, r = call('POST', '/api/auth/login', {'username': 'T0012'})
    check('只发 username 400/BAD_REQUEST', s == 400 and r['code'] == 'BAD_REQUEST', r.get('code'))

    s, r = call('POST', '/api/auth/login', {'username': 'T0012', 'password': '123456'},
                headers={'X-Simulate-Failure': '1'})
    if args.production:
        check('生产环境忽略模拟失败请求头', s == 200 and r.get('code') == 'OK', r.get('code'))
    else:
        check('模拟失败 500/SIMULATED_FAILURE', s == 500 and r.get('code') == 'SIMULATED_FAILURE', r.get('code'))

    s, r = call('GET', '/api/auth/me', token=teacher)
    check('me 返回本人身份', s == 200 and r['data']['username'] == 'T0012')

    s, r = call('GET', '/api/teacher/overview')
    check('无 token 401/UNAUTHORIZED', s == 401 and r['code'] == 'UNAUTHORIZED', r['code'])

    s, r = call('GET', '/api/teacher/overview', token=student)
    check('学生访问教师接口 403/FORBIDDEN', s == 403 and r['code'] == 'FORBIDDEN', r['code'])

    s, r = call('GET', '/api/student/grades', token=teacher)
    check('教师访问学生接口 403', s == 403 and r['code'] == 'FORBIDDEN')

    # ---------- 首页概览 ----------
    s, r = call('GET', '/api/teacher/overview', token=teacher)
    kpi = r['data']['kpi']
    check('概览 KPI 与种子一致', kpi == {'courses': 4, 'batches': 8, 'confirmed': 2, 'missing': 52, 'fail': 13}, kpi)
    check('概览批次顺序按班级', [b['klass'] for b in r['data']['courses'][0]['batches']][:2] == ['计算机2101', '计算机2102'])

    # ---------- 班级 ----------
    s, r = call('GET', '/api/classes', token=teacher)
    check('班级列表 4 个', len(r['data']['classes']) == 4, len(r['data']['classes']))
    check('学生总数 71', r['data']['totalStudents'] == 71, r['data']['totalStudents'])
    check('无班级名单按角色隔离', len(r['data']['unassigned']) == int(admin), r['data']['unassigned'])

    s, r = call('GET', '/api/classes/' + q('计算机2101') + '/students', token=teacher)
    check('计算机2101 名单 9 人', len(r['data']['students']) == 9, len(r['data']['students']))

    if admin:
        s, r = call('POST', '/api/classes', {'name': '测试班级'}, token=teacher)
        check('新建班级 201', s == 201, s)
        s, r = call('POST', '/api/classes', {'name': '测试班级'}, token=teacher)
        check('班级重名 409/CLASS_EXISTS', s == 409 and r['code'] == 'CLASS_EXISTS', r['code'])

        s, r = call('POST', '/api/classes/' + q('计算机2101') + '/students', {'no': '20230155', 'name': '测试生'}, token=teacher)
        check('添加学生 201', s == 201 and r['data']['no'] == '20230155', s)
        s, r = call('POST', '/api/classes/' + q('计算机2101') + '/students', {'no': '20230155', 'name': '重复'}, token=teacher)
        check('学号重复 409/STUDENT_NO_EXISTS', s == 409 and r['code'] == 'STUDENT_NO_EXISTS', r['code'])

        s, r = call('PATCH', '/api/students/20230155', {'name': '测试生改'}, token=teacher)
        check('改姓名 200', s == 200 and r['data']['name'] == '测试生改')

        s, r = call('POST', '/api/students/20230155/transfer', {'toClass': '计算机2102'}, token=teacher)
        check('转班 200', s == 200 and r['data']['to'] == '计算机2102')

        s, r = call('PATCH', '/api/classes/' + q('测试班级'), {'name': '测试班级A'}, token=teacher)
        check('班级重命名 200', s == 200 and r['data']['name'] == '测试班级A')

        # 删除班级：学生转无归属，成绩与批次保留
        s, r = call('DELETE', '/api/classes/' + q('测试班级A'), token=teacher)
        check('删除空班级 200', s == 200, s)

    else:
        for method, path, payload in [
            ('POST', '/api/classes', {'name':'测试班级'}),
            ('PATCH', '/api/classes/'+q('计算机2101'), {'name':'测试班级'}),
            ('DELETE', '/api/classes/'+q('计算机2101'), None),
            ('POST', '/api/classes/'+q('计算机2101')+'/students', {'no':'20230155','name':'测试生'}),
            ('PATCH', '/api/students/20230101', {'name':'测试生'}),
            ('POST', '/api/students/20230101/transfer', {'toClass':'计算机2102'}),
            ('GET', '/api/status-changes', None),
            ('GET', '/api/students/unassigned', None),
            ('PATCH', '/api/students/20230101/enrollment', {'major':'测试','reason':'测试'})]:
            s, r = call(method, path, payload, token=teacher)
            check(method+' '+path+' 教师无学籍管理权限', s == 403 and r['code']=='FORBIDDEN', s)

    # ---------- 课程 ----------
    s, r = call('GET', '/api/courses', token=teacher)
    check('课程列表 4 门', len(r['data']) == 4, len(r['data']))
    s, r = call('POST', '/api/courses', {'code': 'CS109', 'name': '测试课程'}, token=teacher)
    check('新建课程 201', s == 201, s)
    s, r = call('POST', '/api/courses', {'code': 'CS109', 'name': '重复'}, token=teacher)
    check('课程代码重复 409/COURSE_CODE_EXISTS', s == 409 and r['code'] == 'COURSE_CODE_EXISTS', r['code'])

    # ---------- 批次与成绩 ----------
    s, r = call('GET', '/api/courses/CS101/batches/' + q('计算机2101'), token=teacher)
    detail = r['data']
    check('批次详情 8 行', len(detail['grades']) == 8, len(detail['grades']))
    check('批次版本 v7', detail['batch']['version'] == 7)
    check('未录入 2 / 不及格 2 分开统计',
          detail['batch']['missing'] == 2 and detail['batch']['fail'] == 2, detail['batch'])
    zero = [g for g in detail['grades'] if g['score'] == 0]
    check('0 分是合法成绩（judge=fail 而不是 missing）', zero and zero[0]['judge'] == 'fail', zero)

    # 非法值
    s, r = call('PUT', '/api/courses/CS101/batches/' + q('计算机2101') + '/grades',
                {'version': 7, 'grades': [{'no': '20230101', 'score': 101}, {'no': '20230102', 'score': 88.5}]},
                token=teacher)
    check('非法值 400/INVALID_SCORE', s == 400 and r['code'] == 'INVALID_SCORE', r['code'])
    check('非法值逐条点名 2 条', len(r['data']['offenders']) == 2, r['data'].get('offenders'))

    # 版本冲突
    s, r = call('PUT', '/api/courses/CS101/batches/' + q('计算机2101') + '/grades',
                {'version': 1, 'grades': [{'no': '20230101', 'score': 90}]}, token=teacher)
    check('版本冲突 409/VERSION_CONFLICT', s == 409 and r['code'] == 'VERSION_CONFLICT', r['code'])
    check('冲突返回双版本号', r['data'].get('serverVersion') == 7 and r['data'].get('clientVersion') == 1,
          r['data'])

    # 正常保存
    s, r = call('PUT', '/api/courses/CS101/batches/' + q('计算机2101') + '/grades',
                {'version': 7, 'grades': [{'no': '20230101', 'score': 90}]}, token=teacher)
    check('阶段性保存 200 且版本 +1', s == 200 and r['data']['batch']['version'] == 8, r['data'].get('batch'))
    check('保存后仍是草稿（保存≠公布）', r['data']['batch']['status'] == 'draft')

    # 缺项确认
    s, r = call('POST', '/api/courses/CS101/batches/' + q('计算机2101') + '/confirm', {'version': 8}, token=teacher)
    check('缺项确认 400/INCOMPLETE', s == 400 and r['code'] == 'INCOMPLETE', r['code'])
    check('确认被拒逐条点名 2 条', len(r['data']['offenders']) == 2, r['data'].get('offenders'))

    # 补齐后确认
    full = []
    for g in detail['grades']:
        score = {'20230105': 73, '20230107': 64}.get(g['no'], g['score'] if g['score'] is not None else 70)
        full.append({'no': g['no'], 'score': score})
    s, r = call('PUT', '/api/courses/CS101/batches/' + q('计算机2101') + '/grades',
                {'version': 8, 'grades': full}, token=teacher)
    check('补齐保存 200', s == 200 and r['data']['batch']['missing'] == 0, r['data'].get('batch'))
    s, r = call('POST', '/api/courses/CS101/batches/' + q('计算机2101') + '/confirm', {'version': 9}, token=teacher)
    check('全部合法后确认 200', s == 200 and r['data']['batch']['status'] == 'confirmed', r['data'].get('batch'))

    # 确认后学生端应立刻可见（跨页联动）
    s, r = call('GET', '/api/student/grades?semester=2026-1', token=student)
    cs = [g for g in r['data']['grades'] if g['code'] == 'CS101'][0]
    check('确认后学生端看到 CS101 已公布',
          cs['status'] == 'published' and cs['score'] is not None, cs)

    # 已确认只读
    s, r = call('PUT', '/api/courses/CS101/batches/' + q('计算机2101') + '/grades',
                {'version': 10, 'grades': [{'no': '20230101', 'score': 60}]}, token=teacher)
    check('已确认批次改分 403/CONFIRMED_LOCKED', s == 403 and r['code'] == 'CONFIRMED_LOCKED', r['code'])
    s, r = call('DELETE', '/api/courses/CS101/batches/' + q('计算机2101') + '/members/20230101', token=teacher)
    check('已确认批次移出成员 403', s == 403 and r['code'] == 'CONFIRMED_LOCKED', r['code'])

    # 加成员 → 退回草稿
    s, r = call('POST', '/api/courses/CS101/batches/' + q('计算机2101') + '/members',
                {'nos': ['20230201']}, token=teacher)
    check('已确认批次加成员 200', s == 200, s)
    check('加成员后状态退回草稿', r['data']['batch']['status'] == 'draft', r['data'].get('batch'))
    s, r = call('GET', '/api/changes?course=CS101&limit=3', token=teacher)
    check('变更记录含退回草稿', any('草稿' in c['to'] for c in r['data']), [c['change'] for c in r['data']])

    # 草稿批次可移出
    s, r = call('DELETE', '/api/courses/CS101/batches/' + q('计算机2101') + '/members/20230201', token=teacher)
    check('草稿批次移出成员 200', s == 200, s)

    # 课程级统计
    s, r = call('GET', '/api/courses/CS101/stats', token=teacher)
    check('课程级统计 3 个批次', len(r['data']) == 3, len(r['data']))
    check('统计含 zero 字段', 'zero' in r['data'][0], r['data'][0])

    # ---------- 学生成绩 ----------
    s, r = call('GET', '/api/semesters', token=student)
    check('学期 7 个', len(r['data']) == 7, len(r['data']))
    s, r = call('GET', '/api/student/grades?semester=2026-1', token=student)
    data = r['data']
    published = [g for g in data['grades'] if g['status'] == 'published']
    pending = [g for g in data['grades'] if g['status'] == 'pending']
    check('当前学期 6 门课', len(data['grades']) == 6, len(data['grades']))
    # 上一步「加成员 → 退回草稿 → 移出」后 CS101 又变回草稿，所以这里是 4/2
    check('已公布 4 门 / 未公布 2 门', len(published) == 4 and len(pending) == 2,
          (len(published), len(pending)))
    check('未公布行 score 必须为 null', all(g['score'] is None for g in pending), pending)
    check('平均分按已公布计算', data['summary']['avg'] is not None, data['summary'])
    s, r = call('GET', '/api/student/grades?semester=2025-2', token=student)
    check('历史学期全部已公布', all(g['status'] == 'published' for g in r['data']['grades']))
    check('历史学期 6 门', len(r['data']['grades']) == 6, len(r['data']['grades']))

    s, r = call('POST', '/api/auth/logout', token=teacher)
    check('退出 200', s == 200, s)

    print('\n结果：%d 通过 / %d 失败' % (len(PASS), len(FAIL)))
    if FAIL:
        print('失败项：', FAIL)
        sys.exit(1)


if __name__ == '__main__':
    main()
