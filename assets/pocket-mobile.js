(function () {
  if (window.__dshPocketGesturesInstalled) return;
  window.__dshPocketGesturesInstalled = true;

  var toolsVisible;
  function syncTools() {
    var login = document.querySelector('form[action="/pocket-login"]:has(input[name="token"])');
    var settings = document.querySelector('[data-shortcut-modal="settings"]');
    var hasMainPage = !!document.querySelector('[data-sidebar-opener], [data-phase="hero"], [data-phase="active"]');
    var visible = hasMainPage && !login && !isVisible(settings);
    if (visible === toolsVisible) return;
    toolsVisible = visible;
    if (window.PocketUi) window.PocketUi.setToolsVisible(visible);
  }
  new MutationObserver(syncTools).observe(document.documentElement, { childList:true, subtree:true, attributes:true, attributeFilter:['class','style','hidden'] });
  syncTools();

  var composerSelector = '[class$="_scrollBody"] > [class$="_composerSeat"]';
  var measuredSeats = new WeakSet();
  function installTurnNavigator(scroll) {
    if (scroll.querySelector(':scope > .pocket-turn-nav')) return;
    var userMessage = '[data-chat-flow-kind="user"][data-chat-turn]';
    var rail = document.createElement('div');
    rail.className = 'pocket-turn-nav';
    rail.hidden = true;
    rail.tabIndex = 0;
    rail.setAttribute('role', 'slider');
    rail.setAttribute('aria-label', '会话轮次，长按拖动跳转');
    rail.setAttribute('aria-orientation', 'vertical');
    rail.setAttribute('aria-valuemin', '1');
    var ticks = document.createElement('div');
    ticks.className = 'pocket-turn-ticks';
    var preview = document.createElement('div');
    preview.className = 'pocket-turn-preview';
    preview.hidden = true;
    var title = document.createElement('strong');
    var excerpt = document.createElement('span');
    preview.append(title, excerpt);
    rail.append(ticks, preview);
    scroll.appendChild(rail);

    var turns = [], selected = 0, pointer = null, timer, startY, lastY, panning;
    function highlight(index) {
      selected = index;
      rail.setAttribute('aria-valuenow', String(index + 1));
      rail.setAttribute('aria-valuetext', '第 ' + turns[index].dataset.chatTurn + ' 轮');
      var tick = Math.round(index * (ticks.childElementCount - 1) / Math.max(1, turns.length - 1));
      Array.from(ticks.children).forEach(function (line, i) {
        line.dataset.distance = String(Math.min(Math.abs(i - tick), 3));
      });
    }
    function followScroll() {
      if (pointer !== null || rail.hidden || !turns.length) return;
      var top = scroll.getBoundingClientRect().top + 12;
      var lo = 0, hi = turns.length;
      while (lo < hi) {
        var mid = (lo + hi) >>> 1;
        if (turns[mid].getBoundingClientRect().top <= top) lo = mid + 1;
        else hi = mid;
      }
      highlight(Math.max(0, lo - 1));
    }
    function endGesture() {
      clearTimeout(timer);
      pointer = null;
      preview.hidden = true;
      rail.classList.remove('dragging');
    }
    function refresh() {
      endGesture();
      turns = Array.from(scroll.querySelectorAll(userMessage)).filter(function (n) { return n.offsetHeight > 0; });
      rail.hidden = !turns.length || !scroll.closest('[data-phase="active"]') || scroll.clientHeight < 80;
      if (rail.hidden) return;
      var count = Math.min(turns.length, 15);
      if (ticks.childElementCount !== count) {
        ticks.replaceChildren(...Array.from({ length:count }, function () { return document.createElement('i'); }));
      }
      rail.setAttribute('aria-valuemax', String(turns.length));
      rail.style.height = Math.min(scroll.clientHeight - 12, Math.max(48, count * 10 + 14)) + 'px';
      var parentTop = rail.offsetParent.getBoundingClientRect().top;
      rail.style.top = (scroll.getBoundingClientRect().top - parentTop + (scroll.clientHeight - rail.offsetHeight) / 2) + 'px';
      followScroll();
    }
    function pick(y) {
      var rect = rail.getBoundingClientRect();
      var fraction = Math.max(0, Math.min(1, (y - rect.top - 6) / (rect.height - 12)));
      var index = Math.round(fraction * (turns.length - 1));
      if (!preview.hidden && index === selected) return;
      highlight(index);
      var row = turns[index];
      var question = row.querySelector('[data-message-bubble]') || row;
      title.textContent = question.textContent.trim().slice(0, 160) || '第 ' + row.dataset.chatTurn + ' 轮';
      var answers = scroll.querySelectorAll('[data-chat-flow-kind="assistant-step"][data-chat-turn="' + CSS.escape(row.dataset.chatTurn) + '"] [class*="_markdown"]');
      var answer = answers[answers.length - 1];
      excerpt.textContent = answer ? answer.textContent.trim().slice(0, 240) : '';
      preview.hidden = false;
    }
    function jump() {
      var row = turns[selected];
      if (row && scroll.contains(row)) {
        scroll.scrollTop += row.getBoundingClientRect().top - scroll.getBoundingClientRect().top - 6;
      }
    }
    rail.onpointerdown = function (e) {
      if (pointer !== null || !e.isPrimary || e.button !== 0) return;
      pointer = e.pointerId;
      rail.setPointerCapture(pointer);
      startY = lastY = e.clientY;
      panning = false;
      timer = setTimeout(function () { rail.classList.add('dragging'); pick(lastY); }, 350);
    };
    rail.onpointermove = function (e) {
      if (e.pointerId !== pointer) return;
      if (!preview.hidden) pick(e.clientY);
      else if (panning || Math.abs(e.clientY - startY) > 6) {
        clearTimeout(timer);
        panning = true;
        scroll.scrollTop += lastY - e.clientY;
      }
      lastY = e.clientY;
    };
    rail.onpointerup = function (e) {
      if (e.pointerId !== pointer) return;
      if (!preview.hidden) { pick(e.clientY); jump(); }
      endGesture();
      followScroll();
    };
    rail.onpointercancel = rail.onlostpointercapture = endGesture;
    rail.oncontextmenu = function (e) { e.preventDefault(); };
    rail.onkeydown = function (e) {
      var next = { ArrowUp:selected-1, ArrowDown:selected+1, Home:0, End:turns.length-1 }[e.key];
      if (next === undefined || !turns.length) return;
      e.preventDefault();
      highlight(Math.max(0, Math.min(turns.length-1, next)));
      jump();
    };
    scroll.addEventListener('scroll', followScroll, { passive:true });
    new ResizeObserver(refresh).observe(scroll);
    new MutationObserver(function (changes) {
      if (changes.some(function (change) {
        return [...change.addedNodes, ...change.removedNodes].some(function (node) {
          return node.nodeType === 1 && (node.matches(userMessage) || node.querySelector(userMessage));
        });
      })) refresh();
    }).observe(scroll, { childList:true, subtree:true });
    refresh();
  }
  function reserveComposerSpace(seat) {
    if (!seat.matches(composerSelector)) return;
    var scroll = seat.parentElement;
    scroll.setAttribute('data-pocket-composer-scroll', '');
    scroll.style.setProperty('--pocket-composer-height', seat.offsetHeight + 'px');
  }
  var composerSize = new ResizeObserver(function (entries) {
    entries.forEach(function (entry) { reserveComposerSpace(entry.target); });
  });
  function observeComposer(seat) {
    if (measuredSeats.has(seat)) return;
    measuredSeats.add(seat);
    installTurnNavigator(seat.parentElement);
    composerSize.observe(seat);
    reserveComposerSpace(seat);
  }
  document.querySelectorAll(composerSelector).forEach(observeComposer);

  // Keep each cost metric together while the service updates the original label.
  function formatCost(label) {
    if (!label.closest('[data-composer-dock]')) return;
    var value = label.textContent;
    var fields = value.split(/\s*·\s*/).filter(Boolean);
    var copy = label.nextElementSibling;
    if (!copy || !copy.classList.contains('pocket-cost-fields')) {
      copy = document.createElement('span');
      copy.className = 'pocket-cost-fields';
      label.after(copy);
    }
    if (copy.dataset.value === value) return;
    copy.dataset.value = value;
    copy.replaceChildren(...fields.map(function (field) {
      var part = document.createElement('span');
      part.textContent = field;
      return part;
    }));
  }
  document.querySelectorAll('.cm-dl').forEach(formatCost);
  var anchoredMenu = '[role="menu"][style*="position-anchor"]';
  function markTerminalMenu(menu) {
    var anchor = menu.style.getPropertyValue('position-anchor').trim();
    var triggers = document.querySelectorAll('[data-sidebar-right-guide-entry="terminal"] [class$="_menu"]');
    menu.toggleAttribute('data-pocket-terminal-menu', Array.from(triggers).some(function (trigger) {
      return getComputedStyle(trigger).anchorName === anchor;
    }));
  }
  document.querySelectorAll(anchoredMenu).forEach(markTerminalMenu);
  new MutationObserver(function (changes) {
    changes.forEach(function (change) {
      var target = change.target.nodeType === 1 ? change.target : change.target.parentElement;
      var label = target && target.closest('.cm-dl');
      if (label) formatCost(label);
      change.addedNodes.forEach(function (node) {
        if (node.nodeType !== 1 || node.closest('.pocket-cost-fields')) return;
        if (node.matches(anchoredMenu)) markTerminalMenu(node);
        else node.querySelectorAll(anchoredMenu).forEach(markTerminalMenu);
        if (node.matches(composerSelector)) observeComposer(node);
        else node.querySelectorAll(composerSelector).forEach(observeComposer);
        if (node.matches('.cm-dl')) formatCost(node);
        else node.querySelectorAll('.cm-dl').forEach(formatCost);
      });
    });
  }).observe(document.documentElement, { subtree:true, childList:true, characterData:true });

  var sortSelector = '.dsh-ig-gallery-page select.dsh-ig-studio-select-sort';
  var sortDialog = null;

  function closeSort() {
    if (!sortDialog || !sortDialog.open) return false;
    sortDialog.close();
    return true;
  }
  window.__dshPocketCloseSort = closeSort;

  function openSort(select) {
    if (sortDialog || select.disabled) return;
    var dialog = document.createElement('dialog');
    dialog.className = 'pocket-gallery-sort';
    dialog.setAttribute('aria-label', '画廊排序');
    var group = document.createElement('div');
    group.setAttribute('role', 'group');
    dialog.appendChild(group);
    var selected;
    Array.from(select.options).forEach(function (option) {
      var button = document.createElement('button');
      button.type = 'button';
      button.disabled = option.disabled;
      button.textContent = option.label;
      button.setAttribute('aria-pressed', String(option.selected));
      if (option.selected) selected = button;
      button.onclick = function () {
        closeSort();
        if (!select.isConnected || select.selectedIndex === option.index) return;
        select.selectedIndex = option.index;
        select.dispatchEvent(new Event('input', { bubbles:true }));
        select.dispatchEvent(new Event('change', { bubbles:true }));
      };
      group.appendChild(button);
    });
    function position() {
      if (!select.isConnected) { closeSort(); return; }
      var anchor = select.getBoundingClientRect();
      var left = Math.max(8, Math.min(innerWidth - dialog.offsetWidth - 8, anchor.left));
      var top = anchor.bottom + 5;
      if (top + dialog.offsetHeight > innerHeight - 8) top = anchor.top - dialog.offsetHeight - 5;
      dialog.style.left = left + 'px';
      dialog.style.top = Math.max(8, top) + 'px';
    }
    dialog.onclick = function (e) {
      if (e.target === dialog && !group.contains(document.elementFromPoint(e.clientX, e.clientY))) {
        closeSort();
      }
    };
    dialog.onclose = function () {
      window.removeEventListener('resize', position);
      dialog.remove();
      sortDialog = null;
      if (select.isConnected) select.focus({ preventScroll:true });
    };
    sortDialog = dialog;
    document.body.appendChild(dialog);
    dialog.showModal();
    position();
    if (selected) selected.focus({ preventScroll:true });
    window.addEventListener('resize', position);
  }
  function sortTrigger(e) {
    if (!e.target.matches || !e.target.matches(sortSelector)) return;
    if (e.type === 'keydown' && !['Enter', ' ', 'ArrowDown', 'ArrowUp'].includes(e.key)) return;
    e.preventDefault();
    if (e.type !== 'mousedown') openSort(e.target);
  }
  document.addEventListener('mousedown', sortTrigger, true);
  document.addEventListener('click', sortTrigger, true);
  document.addEventListener('keydown', sortTrigger, true);

  function isVisible(el) {
    if (!el) return false;
    var cs = getComputedStyle(el);
    return cs.display !== 'none' && cs.visibility !== 'hidden' && parseFloat(cs.opacity || '1') > 0;
  }

  function getOpenSidebar() {
    var sb = document.querySelector('[data-shortcut-modal="sidebar"]');
    if (!sb || !isVisible(sb)) return null;
    var r = sb.getBoundingClientRect();
    return (r.width > 40 && r.right > 24) ? sb : null;
  }

  function hasOverlayAboveSidebar() {
    var overlays = document.querySelectorAll(
      '[role="menu"], [role="listbox"], [role="dialog"]:not([data-shortcut-modal="sidebar"]), [aria-modal="true"]:not([data-shortcut-modal="sidebar"])'
    );
    for (var i = 0; i < overlays.length; i++) {
      var el = overlays[i];
      if (!isVisible(el)) continue;
      var r = el.getBoundingClientRect();
      if (r.width > 0 && r.height > 0) return true;
    }
    return false;
  }

  function closeSidebar() {
    var sb = getOpenSidebar();
    if (!sb) return false;
    var btn = sb.querySelector('[data-sidebar-toggle]');
    if (btn) {
      btn.click();
      return true;
    }
    var mask = document.querySelector('[data-sidebar-mask]');
    if (mask) {
      mask.click();
      return true;
    }
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true, cancelable: true }));
    return true;
  }
  window.__dshPocketCloseSidebar = closeSidebar;

  // Fallback click handler: tapping anywhere right of the open left sidebar closes it.
  document.addEventListener('click', function (e) {
    var sb = getOpenSidebar();
    if (!sb || hasOverlayAboveSidebar()) return;
    if (sb.contains(e.target)) return;
    var r = sb.getBoundingClientRect();
    if (e.clientX > r.right && !e.target.closest('[data-sidebar-mask]')) {
      e.preventDefault();
      e.stopPropagation();
      closeSidebar();
    }
  }, true);

  // Horizontal finger swipe (left or right side) closes the open left sidebar cleanly.
  var startX = 0, startY = 0, startTime = 0;
  var tracking = false, lockedHorizontal = false, lastDx = 0;
  var activeCol = null, activeMask = null, activeSbWidth = 280;

  function resetDragStyles() {
    if (activeCol) {
      activeCol.style.transition = '';
      activeCol.style.transform = '';
      activeCol = null;
    }
    if (activeMask) {
      activeMask.style.transition = '';
      activeMask.style.opacity = '';
      activeMask = null;
    }
  }

  document.addEventListener('touchstart', function (e) {
    resetDragStyles();
    tracking = false;
    lockedHorizontal = false;
    lastDx = 0;
    if (!e.touches || e.touches.length !== 1) return;
    var sb = getOpenSidebar();
    if (!sb || hasOverlayAboveSidebar()) return;
    var target = e.target;
    if (target && target.closest && target.closest('input, textarea, select')) return;

    var t = e.touches[0];
    startX = t.clientX;
    startY = t.clientY;
    startTime = Date.now();
    tracking = true;
    activeCol = sb.closest('[class*="_sidebarCol"]') || sb;
    activeMask = document.querySelector('[data-sidebar-mask]');
    activeSbWidth = Math.max(sb.getBoundingClientRect().width, 200);
  }, { passive: true, capture: true });

  document.addEventListener('touchmove', function (e) {
    if (!tracking || !e.touches || e.touches.length !== 1) return;
    var t = e.touches[0];
    var dx = t.clientX - startX;
    var dy = t.clientY - startY;
    lastDx = dx;

    if (!lockedHorizontal) {
      if (Math.abs(dx) < 12 && Math.abs(dy) < 12) return;
      if (Math.abs(dy) >= Math.abs(dx) * 0.9) {
        tracking = false;
        return;
      }
      lockedHorizontal = true;
    }

    if (e.cancelable) e.preventDefault();

    // Live finger tracking when swiping left; clamp rightward at 0 so the left edge stays flush.
    var clamped = Math.max(-activeSbWidth, Math.min(0, dx));
    if (activeCol) {
      activeCol.style.transition = 'none';
      activeCol.style.transform = 'translateX(' + clamped + 'px)';
    }
    if (activeMask) {
      activeMask.style.transition = 'none';
      activeMask.style.opacity = String(Math.max(0.08, 1 + clamped / activeSbWidth));
    }
  }, { passive: false, capture: true });

  function finishTouch() {
    if (!tracking) {
      resetDragStyles();
      return;
    }
    var wasLocked = lockedHorizontal;
    var dx = lastDx;
    var dt = Date.now() - startTime;
    tracking = false;
    lockedHorizontal = false;
    lastDx = 0;

    resetDragStyles();
    if (!wasLocked) return;

    var swipeLeftClose = dx <= -44 || (dx <= -20 && dt < 220);
    var swipeRightClose = dx >= 56 || (dx >= 26 && dt < 220);
    if (swipeLeftClose || swipeRightClose) {
      closeSidebar();
    }
  }

  document.addEventListener('touchend', finishTouch, { passive: true, capture: true });
  document.addEventListener('touchcancel', finishTouch, { passive: true, capture: true });
})();
