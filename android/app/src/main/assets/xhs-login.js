// Enhance only the official two-step login prompt on a note or the discovery feed.
// The site owns every form, provider iframe, agreement, QR code and verification step.
function installXhsLogin(onVisibility = visible => window.chuanLoginShade?.postMessage(visible ? 'show' : 'hide')) {
  const css = `
    /* The site's resize transition can retain the previous face's measurements.
       Let the visible face size the card immediately, even as the footer wraps. */
    .xhs-third-party-card[data-chuan-login] {
      box-sizing: border-box;
      height: auto !important;
      max-height: calc(100dvh - 32px) !important;
      overflow-y: auto !important;
      transition-property: width !important;
    }
    .xhs-third-party-card[data-chuan-login="choose"] {
      background: #fff !important;
      color: #202124 !important;
    }
    .xhs-third-party-card[data-chuan-login="choose"] > .xhs-third-party-content,
    [data-chuan-login="choose"] > .chuan-versions-back,
    [data-chuan-login="international"] > .chuan-versions { display: none !important; }
    [data-chuan-login="choose"] > .xhs-third-party-close { color: #555 !important; }
    .chuan-versions {
      display: flex; flex-direction: column; align-items: center;
      padding: 9px 0 7px; gap: 25px;
      font-family: system-ui, sans-serif; text-align: center;
    }
    .chuan-versions h2 {
      margin: 0; padding: 0; color: #222; font: 650 20px/1.4 system-ui, sans-serif;
    }
    .chuan-versions > div {
      display: grid; grid-template-columns: 1fr 1px 1fr; align-items: center; width: 100%;
    }
    .chuan-versions > div::before {
      content: ''; grid-area: 1 / 2; background: #e9e9eb; height: 60px;
    }
    .chuan-versions button, button.chuan-versions-back {
      appearance: none; margin: 0; border: 0; background: transparent; color: #191919;
      font: inherit; display: flex; align-items: center; justify-content: center;
      cursor: pointer; -webkit-tap-highlight-color: transparent; touch-action: manipulation;
    }
    .chuan-versions button {
      flex-direction: column; gap: 11px; padding: 16px 0;
      min-width: 0; border-radius: 18px; line-height: 1; white-space: nowrap;
    }
    .chuan-versions button:active, button.chuan-versions-back:active { background: #f5f5f6; }
    .chuan-versions button:focus-visible, button.chuan-versions-back:focus-visible {
      outline: 2px solid #444; outline-offset: -2px;
    }
    .chuan-versions b {
      display: flex; align-items: center; justify-content: center; height: 34px;
      font: 700 clamp(21px, 7vw, 28px)/1 Arial, sans-serif; letter-spacing: -1.35px;
    }
    .chuan-versions button:first-child b {
      box-sizing: border-box; padding: 0 11px; border-radius: 13px;
      color: white; background: #ff2442; font: 900 19px/1 system-ui, sans-serif; letter-spacing: -.7px;
    }
    .chuan-versions small { color: #66666b; font-size: 13px; line-height: 1.45; }
    button.chuan-versions-back {
      position: absolute; left: 4px; top: 3px; width: 44px; height: 44px;
      border-radius: 50%; color: inherit;
    }
    button.chuan-versions-back::before {
      content: ''; width: 9px; height: 9px; margin-left: 4px;
      border: solid currentColor; border-width: 0 0 1.5px 1.5px; transform: rotate(45deg);
    }`

  const host = '.xhs-overseas-login-host'
  // The site adds reds-modal-open *after* mounting, sometimes without any
  // further DOM insertions. Bind to the cards before the fade starts.
  const prompt = host + ' .xhs-third-party-modal .xhs-third-party-card'
  const secondary = host + ' .xhs-adaptive-login-modal .xhs-login-secondary-card'
  const phoneButton = card => card.querySelector('.xhs-third-party-actions .xhs-third-party-phone-logo')
    ?.closest('button.xhs-third-party-login-button:not(:disabled)')

  function turn(card, direction, entering) {
    if (!card.animate || matchMedia('(prefers-reduced-motion: reduce)').matches) return
    const edge = { transform: 'perspective(920px) rotateY(' + direction * 90 + 'deg)' }
    const face = { transform: 'perspective(920px) rotateY(0deg)' }
    return card.animate(entering ? [edge, face] : [face, edge], {
      duration: entering ? 180 : 140, easing: entering ? 'ease-out' : 'ease-in',
      fill: entering ? 'none' : 'forwards'
    })
  }

  function button(label, onClick) {
    const node = document.createElement('button')
    node.type = 'button'
    node.setAttribute('aria-label', label)
    node.addEventListener('click', onClick)
    return node
  }

  // The website mounts the region list in a separate portal. Only act on the
  // list opened by this tap. If the site changes, leave its normal picker usable.
  const countryList = 'body > .dropdown-container .country-list'
  function selectMainland(card) {
    const region = card.querySelector('div.country-code-select')
    const current = region?.querySelector('.selected-code')
    const opening = new AbortController()
    const options = { capture: true, signal: opening.signal }
    // Keep the method tabs visible while the card turns. The site's delayed
    // autofocus otherwise raises the keyboard across the dial code.
    card.querySelector('label.phone')?.addEventListener('focusin', () => {
      card.querySelector('.xhs-login-tabs button[aria-selected="true"]')?.focus({ preventScroll: true })
    }, options)
    // The portal and its items can mount in different frames. Stop on any
    // manual interaction, including a user choosing a different country.
    const watch = new MutationObserver(() => {
      if (card !== active || !card.isConnected) return stop()
      const codes = document.querySelectorAll(countryList + ' div.country-item > .country-dial-code')
      if (!codes.length) return
      watch.disconnect()
      const mainland = [...codes].filter(code => code.textContent.trim() === '+86')
      if (mainland.length === 1) mainland[0].parentElement.click()
    })
    const timeout = setTimeout(stop, 1000)
    function stop() {
      clearTimeout(timeout)
      watch.disconnect()
      opening.abort()
    }
    window.addEventListener('pointerdown', stop, options)
    window.addEventListener('keydown', stop, options)
    if (current && current.textContent.trim() !== '+86' && !document.querySelector(countryList)) {
      watch.observe(document.body, { childList: true, subtree: true })
      region.click()
    }
    return stop
  }

  // Scope a transition to this one opening. A later prompt must always start fresh.
  let next
  let timer
  function expect(destination, onTimeout) {
    clearTimeout(timer)
    next = destination
    if (next) timer = setTimeout(() => {
      next = null
      onTimeout?.()
    }, 1200)
  }

  function mount(card, initial) {
    let busy = false
    let outgoing
    const choices = document.createElement('section')
    choices.className = 'chuan-versions'
    choices.lang = 'zh-CN'
    const title = document.createElement('h2')
    title.textContent = '选择登录方式'
    const row = document.createElement('div')
    choices.append(title, row)
    const back = button('返回选择登录方式', () => flip('choose'))
    back.className = 'chuan-versions-back'
    for (const [side, name, region] of [
      ['mainland', '小红书', '中国大陆 +86'], ['international', 'rednote', '国际版']
    ]) {
      const pick = button(name + ' ' + region, () => flip(side))
      const mark = document.createElement('b')
      mark.textContent = name
      const caption = document.createElement('small')
      caption.textContent = region
      pick.append(mark, caption)
      row.append(pick)
    }

    async function flip(side) {
      if (busy) return
      busy = true
      const direction = side === 'international' ? -1 : 1
      const keyboard = card.querySelector(':focus-visible')
      outgoing = turn(card, direction, false)
      if (outgoing) await outgoing.finished.catch(() => {})
      if (!card.isConnected || !card.dataset.chuanLogin) return
      const phone = phoneButton(card)
      if (side === 'mainland' && phone && !phone.form) {
        // Keep the original provider buttons accessible if the site changes.
        expect('mainland', () => {
          if (active !== card) return
          outgoing?.cancel()
          card.dataset.chuanLogin = 'international'
          busy = false
        })
        phone.click()
        return
      }
      card.dataset.chuanLogin = side === 'choose' ? side : 'international'
      card.scrollTop = 0
      outgoing?.cancel()
      const incoming = turn(card, -direction, true)
      if (keyboard) (side === 'choose' ? row.lastChild : back).focus({ preventScroll: true })
      if (incoming) await incoming.finished.catch(() => {})
      busy = false
    }

    card.dataset.chuanLogin = initial || 'choose'
    card.append(choices, back)
    if (initial) turn(card, 1, true)
    return () => {
      outgoing?.cancel()
      delete card.dataset.chuanLogin
      choices.remove()
      back.remove()
    }
  }

  let active
  let unmount
  let visible = false
  function setVisible(value) {
    if (visible === value) return
    visible = value
    onVisibility(value)
  }
  function sync() {
    const card = document.querySelector(secondary) || document.querySelector(prompt)
    // One backdrop spans the chooser, official provider list, phone and QR views.
    setVisible(!!card)
    if (card === active) return
    unmount?.()
    unmount = active = null
    if (!card) return
    if (card.matches(secondary)) {
      const back = card.querySelector('.xhs-third-party-back')
      const mainland = next === 'mainland'
      if (!back || !card.querySelector('.xhs-login-tabs') ||
          mainland && !card.querySelector('.country-code-select .selected-code')) return
      const returning = () => expect(mainland ? 'choose' : 'international')
      back.addEventListener('click', returning, true)
      let stop
      unmount = () => {
        stop?.()
        back.removeEventListener('click', returning, true)
      }
      if (mainland) {
        turn(card, -1, true)
        stop = selectMainland(card)
      }
    } else {
      const phone = phoneButton(card)
      if (!phone || phone.form || !card.querySelector(':scope > .xhs-third-party-content')) return
      unmount = mount(card, next === 'mainland' ? null : next)
    }
    expect(null)
    active = card
  }

  // Login is a lazy portal under body. Ignore changes to the feed and the
  // contents of the forms, including each refresh of the website's QR code.
  const observer = new MutationObserver(records => {
    if (records.some(({ target }) => target === document.body || target.parentNode === document.body ||
        target.closest?.(host) && (!active || !active.contains(target)))) sync()
  })
  let enabled = false
  function setEnabled(value) {
    if (value === enabled) return
    enabled = value
    if (enabled) {
      observer.observe(document, { childList: true, subtree: true })
      sync()
    } else {
      observer.disconnect()
      setVisible(false)
      expect(null)
      unmount?.()
      unmount = active = null
    }
  }
  return { css, setEnabled }
}
