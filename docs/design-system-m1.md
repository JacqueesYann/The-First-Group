# 学绩台设计规范 · M1

全局入口为 `frontend-src/src/styles/main.css`。按 tokens、base、pages、states、login、interaction、components 的顺序加载。优先调整语义变量，页面只负责布局，组件状态集中在 components.css。API 和 MOCK 共用样式入口。

## 基础样式

| 用途 | 变量 | 取值 |
|---|---|---|
| 背景、表面、分隔线 | --bg、--surface、--line | #F7F8FA、#FFFFFF、#E7E9EE |
| 主文字、次级文字、辅助文字 | --ink、--muted、--faint | #171A21、#667085、#98A2B3 |
| 主操作、键盘焦点 | --primary | #2563EB |
| 成功、警告、错误 | --success、--warning、--error | #16A37A、#E6A23C、#E05252 |
| 浅色底上的状态文字 | --success-ink、--warning-ink、--error-ink | #087455、#8D5109、#B63232 |

中文由系统中文字体渲染，英文和数字使用本地 Inter 可变字体。成绩、数量使用等宽数字。标题 28px，副标题和正文 14px，模块标题 18px，卡片标题 15px，辅助信息 12px。统计数字桌面 32px、窄屏 30px。标题与数字采用 600–700 字重。

间距使用 --space-1 到 --space-8，依次为 4、8、12、16、24、32、48、64px。圆角使用 --radius-sm、--radius、--radius-lg、--radius-xl，依次为 6、10、14、18px。头像、圆点保留圆形。卡片采用白底与 1px 分隔线。浮层使用 --shadow-pop。

## 组件

| 组件 | 复用入口 | 交互及状态 |
|---|---|---|
| Button | .btn、.btn-primary、.btn-ghost、.btn-soft、.btn-danger | 默认高 40px，小号 36px。悬停及按下改变底色，危险操作使用深红 |
| Input | .input、.score-input | 悬停加深边框，焦点显示轮廓，错误配合 .error 或 aria-invalid 和字段提示 |
| Select | .select、.semester-select、.input 内的 select | 保留原生选择行为，按下强调边框，禁用降低透明度 |
| Checkbox、Radio | 原生 checkbox 和 radio | 选中使用品牌色，悬停及键盘聚焦有轮廓，按下加深，错误用 aria-invalid |
| Card | .card、.panel、.is-interactive | 静态卡片保持平面。交互卡片悬停强调边框，选中使用浅蓝底 |
| Table | .table、.num | 表头浅灰，行间分隔，悬停高亮。可交互行使用 .is-interactive，已选行用 aria-selected |
| Modal | .dialog-backdrop、.dialog-card | 居中、有遮罩和滚动上限，关闭按钮提供悬停、焦点与按下反馈 |
| Drawer | .drawer | 右侧面板，最大宽 440px，内部滚动，进入时水平移动 12px |
| Popover | .popover、.notif-panel | 由触发器定位，内部按钮负责悬停、焦点、按下和禁用反馈 |
| Toast | .toast-host、.toast | 底部反馈，状态图标配文字，关闭按钮接收点击 |
| Badge | .badge、.pill、.tag | 状态文字配浅色底。可点击时使用原生按钮 |
| Tabs | .seg、.chip-tabs | 选中使用 .active 或 aria-selected，悬停与按下区分底色 |
| Dropdown | .dropdown | 菜单项用 button 或 role=menuitem，当前项用 aria-current |

控件支持默认、悬停、键盘聚焦、按下、禁用和错误反馈。禁用优先使用原生 disabled，错误容器使用 .is-error。静态容器通过内部控件响应操作。aria-disabled 和 .is-disabled 仅表达状态，调用方负责阻止激活。Drawer、Dropdown 和 Radio 提供样式约定，后续接入时由调用方负责开关、焦点管理和键盘行为。

## 动效与适配

普通交互 150ms，浮层 200ms，页面进入 220ms，缓动为 cubic-bezier(.2,.7,.25,1)。减少动态效果时关闭 CSS 动画和过渡。登录画布沿用自己的系统偏好监听。900px 及以下使用横向导航，740px 及以下压缩留白并调整成绩表布局。

## 修改范围

- frontend-src/src/styles/ 下的 tokens.css、base.css、pages.css、states.css、login.css、interaction.css、main.css，以及新增的 components.css。
- frontend-src/src/components/AppShell.vue 和 frontend-src/src/pages/ 下的 TeacherHomePage.vue、MyGradesPage.vue、WorkspacePage.vue。
- frontend-src/src/assets/inter/inter-latin-wght-normal.woff2 和 frontend-src/public/inter-LICENSE.txt。字体来自 @fontsource-variable/inter 5.3.2，采用 SIL OFL 1.1。
- 构建输出位于 frontend-src/dist、src/main/resources/static 和根目录 app.jar。
