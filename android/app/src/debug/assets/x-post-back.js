// Only installed on the first direct permalink after the reader's X home entry.
// Keep X's own button, but follow the WebView's actual history on this entry.
function installPostBack(permalink) {
  if (window !== top || !['https://x.com', 'https://www.x.com', 'https://mobile.x.com'].includes(location.origin)) return
  const path = new URL(permalink).pathname.toLowerCase()
  const entry = window.navigation?.currentEntry?.key
  const atPost = () => location.pathname.replace(/\/$/, '').toLowerCase() === path
    && entry === window.navigation?.currentEntry?.key
  if (!atPost() || !/^\/(?:\w+|i\/web)\/status\/\d+$/.test(path)) return
  window.addEventListener('click', event => {
    if (!event.isTrusted || event.defaultPrevented || !atPost() || history.length < 2) return
    const button = event.target?.closest?.('button,[role="button"]')
    if (!button || button.closest('article,[role="article"],[role="dialog"],[aria-modal="true"]')) return
    if (button.getAttribute('data-testid') !== 'app-bar-back'
      && !/^(?:Back|Go back|返回|后退|後退|返回上一[页頁])$/i.test(button.getAttribute('aria-label') || '')) return
    const rect = button.getBoundingClientRect()
    if (rect.top < 0 || rect.top > 64 || rect.left > 72) return
    event.preventDefault()
    event.stopImmediatePropagation()
    history.back()
  }, true)
}
