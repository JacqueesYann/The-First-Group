// All results are computed from the current account's published records.
export function stage(row) {
  return row.outcome ? 'closed' : row.feedback ? 'close' : row.plan_text ? 'reply' : 'plan'
}

export function actionable(row, student) {
  const step = stage(row)
  return student ? step === 'reply' : step === 'plan' || step === 'close'
}

export function queue(rows, student, filter, query) {
  const term = query.trim().toLowerCase()
  const rank = student ? ['reply', 'plan', 'close', 'closed'] : ['close', 'plan', 'reply', 'closed']
  return rows.filter(row => {
    const match = filter === 'all' || filter === stage(row)
      || (filter === 'mine' && actionable(row, student))
      || (filter === 'results' && row.exams.some(e => e.result_score != null))
      || (filter === 'pending' && row.exams.some(e => e.result_score == null))
    return match && [row.name, row.code, row.student_no, row.student_name, row.class_name, row.semester_id]
      .some(value => String(value ?? '').toLowerCase().includes(term))
  }).sort((a, b) => rank.indexOf(stage(a)) - rank.indexOf(stage(b))
    || b.assessment.risk - a.assessment.risk || a.score - b.score
    || b.semester_id.localeCompare(a.semester_id))
}

export function comparison(exam) {
  if (exam.result_score == null) return '已报名 · 待录入'
  const diff = exam.result_score - exam.original_score
  const change = diff === 0 ? '持平' : (diff > 0 ? '+' : '−') + Math.abs(diff) + ' 分'
  return exam.original_score + ' → ' + exam.result_score + ' 分（' + change + '）'
}

export function suggestion(row) {
  const completed = row.exams.filter(e => e.result_score != null)
  const passed = completed.some(e => e.result_score >= 60)
  const next = passed ? '请整理这次复测中已掌握的题型，并在一周后完成一次巩固练习。'
    : row.score === 0 ? '请先与老师核对本次考试的出勤和交卷记录，再一起确定补学内容。'
    : row.score >= 50 ? '请选两道失分最多的题，标出错误步骤，三天内独立重做并反馈。'
    : '请整理两个最难掌握的知识点，各完成一道基础题，本周带上解题步骤参加答疑。'
  const history = row.assessment
  const trend = history.termCount >= 2 && history.trendSlope < -3
    ? '近期学期均分呈下降趋势，建议和老师一起对比近两学期的学习安排。' : ''
  const evidence = completed.map(e => (e.kind === 'makeup' ? '补考' : '重修') + e.result_score + ' 分').join('，')
  return row.name + '原成绩 ' + row.score + ' 分' + (evidence ? '，' + evidence : '') + '。' + next + trend
}

// Each attempt is compared to its registration snapshot, not the current course score.
export function examSummary(rows) {
  let completed = 0, pending = 0, passed = 0, difference = 0
  for (const row of rows) {
    for (const exam of row.exams) {
      if (exam.result_score == null) { pending++; continue }
      completed++
      if (exam.result_score >= 60) passed++
      difference += exam.result_score - exam.original_score
    }
  }
  return { completed, pending, passed, meanChange: completed ? +(difference / completed).toFixed(1) : null }
}
