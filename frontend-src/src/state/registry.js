/**
 * 原型状态注册表（唯一事实源）
 *
 * 数量：60 个注册状态 —— 六页 59 + P0 统一拒绝 1。
 * 分布：登录 7 · 教师首页 7 · 班级与学生 11 · 我的课程 7 ·
 *       课程工作台 18 · 我的成绩 9 · 全局拒绝 1。
 * 与 work/work/assets/js/registry.js 的 LIST 逐条对齐（id 与标题一致），
 * 差别只有一处：work 里除 6 个主状态外均为「第二步补齐」占位，
 * 这里每个状态都有独立的 preset 与可观察差异，总数由 STATES.length 自动统计，
 * 不在文档里手工写死。
 */

export const PAGES = {
  login: { no: 'P1', title: '登录', role: '未登录者', tone: 'sky' },
  'teacher-home': { no: 'P2', title: '教师首页', role: '教师', tone: 'primary' },
  classes: { no: 'P3', title: '班级与学生', role: '教师', tone: 'lavender' },
  courses: { no: 'P4', title: '我的课程', role: '教师', tone: 'peach' },
  workspace: { no: 'P5', title: '课程工作台', role: '教师', tone: 'mint' },
  'my-grades': { no: 'P6', title: '我的成绩', role: '学生', tone: 'rose' },
  denied: { no: 'P0', title: '应用外壳 · 统一拒绝', role: '教师、学生', tone: 'amber' },
}

const S = (id, page, title, preset = {}, note = '') => ({ id, page, title, preset, note, code: id.slice(0, 3) })

export const STATES = [
  /* ---------------- P1 登录（7） ---------------- */
  S('S01-登录-初始', 'login', '初始', { phase: 'initial' }, '空表单、品牌与演示入口'),
  S('S01-登录-提交中', 'login', '提交中', { phase: 'pending' }, '预填教师凭据并卡在等待态：按钮禁用、输入保留'),
  S('S01-登录失败-凭据错误', 'login', '失败 · 凭据错', { phase: 'invalid' }, '口令不匹配：留在登录页并指出字段'),
  S('S01-登录失败-帐号停用', 'login', '失败 · 帐号停用', { phase: 'disabled' }, '20230110 已停用：说明原因，不进入工作台'),
  S('S01-登录失败-提交失败', 'login', '失败 · 提交失败', { phase: 'fail' }, '请求失败（与凭据错误是不同结果），可重试'),
  S('S01-登录成功-按角色分流', 'login', '成功 · 分流', { phase: 'success' }, '教师→教师首页、学生→我的成绩，显示身份'),
  S('S02-登录已过期-被拦截进入', 'login', '被拦截进入', { phase: 'expired', from: 'workspace' }, '未登录访问受保护页：解释并保留目标页'),

  /* ---------------- P2 教师首页（7） ---------------- */
  S('S20-部分已确认', 'teacher-home', '有数据 · 部分已确认', { variant: 'partial' }, '默认：2/8 批次已确认'),
  S('S20-全部草稿', 'teacher-home', '有数据 · 全部草稿', { variant: 'alldraft' }, '已确认数为 0，草稿状态突出'),
  S('S20-某班全班未录入', 'teacher-home', '有数据 · 某班全班未录入', { variant: 'allmissing' }, 'CS101 × 计算机2102：未录入 30/30'),
  S('S20-某班暂无学生', 'teacher-home', '有数据 · 某班无人', { variant: 'emptystudents' }, '数据科学2202：暂无学生，不伪造进度'),
  S('S20-空-教师无课程', 'teacher-home', '空 · 无课程', { variant: 'nocourses' }, '空态 + 新建/加入课程引导'),
  S('S20-首页概览-加载中', 'teacher-home', '加载中', { variant: 'loading' }, '骨架占位，不显示旧数据'),
  S('S20-首页概览-加载失败', 'teacher-home', '失败', { variant: 'error' }, '错误说明 + 重试'),

  /* ---------------- P3 班级与学生（11） ---------------- */
  S('S04-未选班级-引导态', 'classes', '未选班级 · 引导态', { variant: 'noselect' }, '右侧引导先选班级，不显示错误名单'),
  S('S04-班级目录-加载中', 'classes', '左右栏加载中', { variant: 'loading' }, '目录与名单骨架'),
  S('S04-班级目录-加载失败', 'classes', '左右栏失败', { variant: 'error' }, '失败提示 + 重试'),
  S('S04-空-无班级', 'classes', '左栏空 · 无班级', { variant: 'noclass' }, '空态 + 创建首个班级'),
  S('S05-添加学生-操作成功', 'classes', '操作成功 · 添加学生', { variant: 'addsuccess' }, '新成员进名单、计数更新、成功反馈'),
  S('S05-添加学生-被拒-学号已存在', 'classes', '操作被拒 · 学号已存在', { variant: 'dupno' }, '弹窗指出重复学号，不新增记录'),
  S('S05-空-该班无学生', 'classes', '右栏空 · 该班无学生', { variant: 'emptyroster' }, '选中数据科学2202：名单空态'),
  S('S06-重命名班级-只改名不动名单', 'classes', '重命名班级', { variant: 'rename' }, '改名后名单与历史关系数量不变'),
  S('S07-删除班级-不级联删学生与成绩', 'classes', '删除班级 · 危险确认', { variant: 'delete' }, '危险确认写明不级联删除'),
  S('S08-搜索学生-无匹配', 'classes', '搜索无匹配', { variant: 'searchnone' }, '计数 0 与空结果提示'),
  S('S08-搜索学生-有结果', 'classes', '搜索有结果', { variant: 'searchhit' }, '仅显示匹配学生，计数准确'),

  /* ---------------- P4 我的课程（7） ---------------- */
  S('S09-有数据', 'courses', '有数据', { variant: 'ok' }, '默认课程卡片集'),
  S('S09-全部已确认', 'courses', '全部已确认', { variant: 'alldone' }, '进度 100%，筛到「全部已确认」'),
  S('S09-新建课程-被拒-课程代码重复', 'courses', '操作被拒 · 课程代码重复', { variant: 'dupcode' }, '弹窗指出重复代码，不产生重复课程'),
  S('S09-空-无课程', 'courses', '空 · 无课程', { variant: 'empty' }, '空态 + 创建课程'),
  S('S09-课程列表-加载中', 'courses', '加载中', { variant: 'loading' }, '卡片加载占位'),
  S('S09-课程列表-加载失败', 'courses', '失败', { variant: 'error' }, '失败 ≠ 空列表，提供重试'),
  S('S09-课程无人', 'courses', '课程无人', { variant: 'nomembers' }, '课程存在但成员为 0，可进工作台加成员'),

  /* ---------------- P5 课程工作台（18） ---------------- */
  S('S02-凭据过期-会话失效', 'workspace', '会话失效 · 跳回登录', { variant: 'expired' }, '成绩区不可操作，保留目标路径'),
  S('S10-无班级归属-不进按班名单', 'workspace', '无班级归属提示', { variant: 'unassigned' }, '郑楠单列，不计入班级批次'),
  S('S10-空-该课无成员', 'workspace', '空 · 该课无成员', { variant: 'nomembers', course: 'CS105', klass: '数据科学2202' }, '成员空态，成绩区不伪造学生行'),
  S('S11-搜索学生-无匹配', 'workspace', '搜索无匹配', { variant: 'searchnone' }, '成员搜索空结果，不影响成绩'),
  S('S11-确认批次-加成员退回草稿', 'workspace', '已确认批次 · 加成员', { variant: 'addmember', course: 'CS102' }, '退回草稿 + 只增不改的记录'),
  S('S12-确认批次-移出被拒', 'workspace', '已确认批次 · 移出成员', { variant: 'removedenied', course: 'CS104' }, '拒绝移出并解释保护规则'),
  S('S13-草稿-有未录入', 'workspace', '草稿 · 有未录入', { variant: 'draft' }, '默认：2 人未录入、含 0 分'),
  S('S13-成绩区-加载中', 'workspace', '加载中', { variant: 'loading' }, '成绩区骨架，不显示成 0 分'),
  S('S13-成绩区-加载失败', 'workspace', '失败', { variant: 'error' }, '失败提示，禁止保存过期数据'),
  S('S13-空-该班无可录学生', 'workspace', '空 · 该班无可录学生', { variant: 'noroster', course: 'CS103' }, '批次无学生，表格空态'),
  S('S13-非法值-逐条点名', 'workspace', '非法值', { variant: 'invalid' }, '行内高亮 + 逐条点名，阻止保存'),
  S('S14-草稿-全部已录', 'workspace', '草稿 · 全部已录', { variant: 'allentered' }, '未录入 0，可进入最终确认'),
  S('S15-最终确认-被拒', 'workspace', '确认被拒', { variant: 'confirmdenied' }, '列出需修正学生，批次仍为草稿'),
  S('S16-他班不受影响', 'workspace', '他班不受影响', { variant: 'otherbatch' }, '切换班级后数据与统计互不污染'),
  S('S16-已确认-该班只读', 'workspace', '已确认 · 只读', { variant: 'readonly', course: 'CS102' }, '成绩不可编辑，说明确认后只读'),
  S('S17-并发冲突-拒绝后写', 'workspace', '并发冲突', { variant: 'conflict' }, '版本落后时拒绝覆盖，保留本地修改提示'),
  S('S19-课程级统计-未录入不并入不及格', 'workspace', '课程级统计', { variant: 'stats' }, '未录入独立计数；0 分与低分计入不及格'),
  S('S21-成绩变更记录-确认前改动留痕', 'workspace', '成绩变更记录', { variant: 'changes' }, '时间/操作者/对象/前后值可读'),

  /* ---------------- P6 我的成绩（9） ---------------- */
  S('S18-混合-部分已公布', 'my-grades', '混合 · 部分已公布', { variant: 'mixed' }, '默认：4 门已公布、2 门未公布'),
  S('S18-已公布-不及格', 'my-grades', '已公布 · 不及格', { variant: 'fail' }, '玫红不及格状态参与统计'),
  S('S18-已公布-及格', 'my-grades', '已公布 · 及格', { variant: 'pass' }, '及格成绩参与平均与图表'),
  S('S18-已公布-零分', 'my-grades', '已公布 · 零分', { variant: 'zero' }, '0/100 合法、判不及格、不显示为未录入'),
  S('S18-成绩总览-加载中', 'my-grades', '加载中', { variant: 'loading' }, '总览/图表/表格加载占位'),
  S('S18-成绩总览-加载失败', 'my-grades', '失败', { variant: 'error' }, '失败提示，不暴露上学期数据'),
  S('S18-未公布', 'my-grades', '未公布', { variant: 'allpending' }, '全部未公布：不出现任何分值'),
  S('S18-空-未加入任何课程', 'my-grades', '空 · 未加入任何课程', { variant: 'empty' }, '空态，无除零、无伪造平均分'),
  S('S22-筛选-无匹配', 'my-grades', '筛选无匹配', { variant: 'nomatch' }, '筛选 + 搜索无结果，清除可恢复'),

  /* ---------------- P0 全局拒绝（1） ---------------- */
  S('S03-越权与资源不存在-统一拒绝', 'denied', '越权 / 资源不存在 · 统一拒绝', { variant: 'denied' }, '中性统一拒绝，不泄漏资源是否存在'),
]

export const byId = (id) => STATES.find((s) => s.id === id)
export const forPage = (page) => STATES.filter((s) => s.page === page)
export const defaultFor = (page) => forPage(page)[0]
export const countByPage = () => Object.keys(PAGES).reduce((acc, key) => {
  acc[key] = forPage(key).length
  return acc
}, {})

/** 状态标题：页面 · 状态 · 学绩台（与 work 的 document.title 口径一致） */
export function titleFor(page, state) {
  return `${PAGES[page].title} · ${state ? state.title : '默认'} · 学绩台`
}
