// Keep Tab inside the active dialog, including in browsers that tab to the URL bar.
function cycleFocus(event) {
  if (event.key !== 'Tab' || event.defaultPrevented) return
  const dialog = event.currentTarget
  const controls = [...dialog.querySelectorAll(
    'button, a[href], input, textarea, select, summary, [tabindex]',
  )].filter(el => el.tabIndex >= 0 && !el.matches(':disabled') && !el.closest('[inert]') &&
    el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden')
  if (!controls.length) {
    event.preventDefault()
    return
  }
  const first = controls[0]
  const last = controls.at(-1)
  if (!controls.includes(document.activeElement) ||
      document.activeElement === (event.shiftKey ? first : last)) {
    event.preventDefault()
    const target = event.shiftKey ? last : first
    target.focus()
  }
}

// Persistent dialogs (search, profile and course details) manage their own lifecycle.
export const vFocusLoop = {
  mounted(el) { el.addEventListener('keydown', cycleFocus) },
  beforeUnmount(el) { el.removeEventListener('keydown', cycleFocus) },
}

export const vModal = {
  mounted(el) {
    vFocusLoop.mounted(el)
    el.showModal()
    el.querySelector('input:not(:disabled):not([type="checkbox"]), select:not(:disabled)')?.focus()
  },
  beforeUnmount(el) {
    vFocusLoop.beforeUnmount(el)
    el.close()
  },
}
