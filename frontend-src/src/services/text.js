/** 把历史文案中的简单 HTML 标记降级为纯文本，避免用 v-html 渲染服务端或用户输入。 */
export function plainText(value) {
  return String(value == null ? '' : value).replace(/<[^>]*>/g, '')
}
