// Only replay edits if the server still has the original value and identity.
export function reconcile(original, edits, latest, locked, remarks = new Map()) {
  const scores = reconcileField(original, edits, latest, locked, 'score')
  const notes = reconcileField(original, remarks, latest, locked, 'remark')
  return { retained: scores.retained, retainedRemarks: notes.retained,
    decisions: [...scores.decisions, ...notes.decisions] }
}

function reconcileField(original, edits, latest, locked, field) {
  const base = new Map(original.map(row => [row.no, row]))
  const current = new Map(latest.map(row => [row.no, row]))
  const retained = new Map()
  const decisions = []
  for (const [no, input] of edits) {
    const old = base.get(no)
    const remote = current.get(no)
    const local = String(input ?? '').trim() || null
    const reason = !remote ? '已移出' : remote.name !== old?.name ? '姓名变更' : locked ? '已公布' : ''
    if (!reason && String(remote[field] ?? '') === String(local ?? '')) continue
    if (!reason && (old[field] ?? '') === (remote[field] ?? '')) retained.set(no, input)
    else decisions.push({ field, no, name: old?.name, before: old?.[field], local, server: remote?.[field], reason, choice: '' })
  }
  return { retained, decisions }
}
