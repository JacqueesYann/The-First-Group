// Only replay edits if the server still has the original value and identity.
export function reconcile(original, edits, latest, locked) {
  const base = new Map(original.map(row => [row.no, row]))
  const current = new Map(latest.map(row => [row.no, row]))
  const retained = new Map()
  const decisions = []
  for (const [no, input] of edits) {
    const old = base.get(no)
    const remote = current.get(no)
    const local = String(input ?? '').trim() || null
    const reason = !remote ? '已移出' : remote.name !== old?.name ? '姓名变更' : locked ? '已公布' : ''
    if (!reason && String(remote.score ?? '') === String(local ?? '')) continue
    if (!reason && old.score === remote.score) retained.set(no, input)
    else decisions.push({ no, name: old?.name, before: old?.score, local, server: remote?.score, reason, choice: '' })
  }
  return { retained, decisions }
}
