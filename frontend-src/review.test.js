import test from 'node:test'
import assert from 'node:assert/strict'
import { reconcile } from './src/services/review.js'

const rows = [null, 50, 60, 70, 80, 90].map((score, no) => ({ no, score, name: '学生' + no }))
test('保留零分及清空操作，跳过同值，隔离双方修改、移出及改名', () => {
  const edits = new Map(['0', '', '67', '71', '82', '95'].map((value, i) => [i, value]))
  const latest = rows.slice(0, 5).map(row => ({ ...row }))
  latest[2].score = 67
  latest[3].score = 75
  latest[4].name = '新姓名'
  const { retained, decisions } = reconcile(rows, edits, latest, false)
  assert.deepEqual([...retained], [[0, '0'], [1, '']])
  assert.deepEqual(decisions.map(d => [d.no, d.reason]), [[3, ''], [4, '姓名变更'], [5, '已移出']])
  assert.equal(decisions[0].server, 75)
})
test('已公布的批次不得自动重放', () => {
  const result = reconcile(rows, new Map([[0, '55']]), rows, true)
  assert.equal(result.retained.size, 0)
  assert.equal(result.decisions[0].reason, '已公布')
})

test('分数和备注独立合并，保留清空、同值去重和字段冲突', () => {
  const base = [{ no: 1, name: '甲', score: 80, remark: '原' }]
  const merge = (row, note, locked = false) => reconcile(base, new Map([[1, '81']]),
    [{ ...base[0], ...row }], locked, new Map([[1, note]]))
  assert.equal(merge({ score: 82 }, '').retainedRemarks.get(1), '')
  assert.equal(merge({ remark: '新' }, '新').decisions.length, 0)
  assert.equal(merge({ remark: '新' }, '本地').retained.get(1), '81')
  assert.deepEqual(merge({ score: 82, remark: '新' }, '本地').decisions.map(d => d.field), ['score', 'remark'])
  assert.equal(merge({}, '本地', true).decisions[1].reason, '已公布')
  assert.equal(merge({ name: '乙' }, '本地').decisions[1].reason, '姓名变更')
})
