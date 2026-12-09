// Sleigh List client-side behavior. Pages are rendered by Spring Boot;
// this file only adds small touches on top of plain HTML forms.
(function () {
    function toast(message) {
        var old = document.querySelector('.toast');
        if (old) old.remove();
        var el = document.createElement('div');
        el.className = 'toast';
        el.setAttribute('role', 'status');
        el.textContent = message;
        document.body.appendChild(el);
        setTimeout(function () { el.classList.add('is-hiding'); }, 3000);
        setTimeout(function () { el.remove(); }, 3500);
    }

    function passwordsMatch(form) {
        var a = form.querySelector('[name="password"]');
        var b = form.querySelector('[name="passwordRepeat"]');
        var msg = form.querySelector('[data-mismatch]');
        var ok = !a || !b || a.value === b.value;
        if (msg) msg.hidden = ok;
        if (!ok && b) b.focus();
        return ok;
    }

    document.querySelectorAll('form[data-go], form[data-shell]').forEach(function (form) {
        form.addEventListener('submit', function (e) {
            e.preventDefault();
            if (form.hasAttribute('data-match-passwords') && !passwordsMatch(form)) return;
            if (form.dataset.shell) {
                toast(form.dataset.shell + ': not connected yet');
                return;
            }
            var next = form.dataset.go;
            var carry = form.dataset.carry;
            if (carry) {
                var field = form.querySelector('[name="' + carry + '"]');
                if (field && field.value) next += '?' + carry + '=' + encodeURIComponent(field.value);
            }
            window.location.href = next;
        });
    });

    // Query-string notices, e.g. login.html?error=...
    var params = new URLSearchParams(window.location.search);
    document.querySelectorAll('[data-query-notice]').forEach(function (el) {
        if (params.has(el.dataset.queryNotice)) el.hidden = false;
    });
    // Elements that show the text of a query parameter, e.g. the server's error message.
    document.querySelectorAll('[data-query-text]').forEach(function (el) {
        var value = params.get(el.dataset.queryText);
        if (value) {
            el.textContent = value;
            el.hidden = false;
        }
    });

    // Server flash messages fade out on their own.
    document.querySelectorAll('[data-flash]').forEach(function (el) {
        setTimeout(function () { el.classList.add('is-hiding'); }, 3500);
        setTimeout(function () { el.remove(); }, 4000);
    });

    // Forms that ask before doing something destructive.
    document.querySelectorAll('form[data-confirm]').forEach(function (form) {
        form.addEventListener('submit', function (e) {
            if (!window.confirm(form.dataset.confirm)) e.preventDefault();
        });
    });

    // Register: block submit when the two passwords differ.
    document.querySelectorAll('form[data-match-passwords]:not([data-go]):not([data-shell])').forEach(function (form) {
        form.addEventListener('submit', function (e) {
            if (!passwordsMatch(form)) e.preventDefault();
        });
    });

    // check-email.html: show the address and handle "Resend email" with a cooldown.
    var email = params.get('email');
    document.querySelectorAll('[data-email]').forEach(function (el) {
        if (email) el.textContent = email;
    });
    document.querySelectorAll('form[data-resend]').forEach(function (form) {
        var btn = form.querySelector('button');
        var status = document.querySelector('[data-resend-status]');
        var seconds = parseInt(form.dataset.cooldown || '60', 10);
        var label = btn.textContent;
        var timer = null;

        function startCooldown() {
            var left = seconds;
            btn.disabled = true;
            btn.textContent = 'Resend in ' + left + 's';
            timer = setInterval(function () {
                left -= 1;
                if (left <= 0) {
                    clearInterval(timer);
                    btn.disabled = false;
                    btn.textContent = label;
                } else {
                    btn.textContent = 'Resend in ' + left + 's';
                }
            }, 1000);
        }

        form.addEventListener('submit', function (e) {
            e.preventDefault();
            if (btn.disabled) return;
            if (status) status.textContent = 'Sent again. (Shell preview: no email actually goes out yet.)';
            startCooldown();
        });
        startCooldown(); // the first email was just sent
    });

    // Sort dropdown on products.html submits the filter form right away.
    document.querySelectorAll('[data-autosubmit]').forEach(function (el) {
        el.addEventListener('change', function () {
            var form = el.form || el.closest('form');
            if (form) form.submit();
        });
    });

    // AI gift finder: examples fill every question; submitting shows the
    // AI loading panel while the server asks Gemini and searches.
    var finderForm = document.querySelector('[data-finder]');
    if (finderForm) {
        finderForm.querySelectorAll('.example').forEach(function (btn) {
            btn.addEventListener('click', function () {
                ['who', 'likes', 'prefs', 'budget'].forEach(function (name) {
                    var field = finderForm.elements[name];
                    if (field) field.value = btn.getAttribute('data-' + name) || '';
                });
                finderForm.elements.likes.focus();
            });
        });

        var loading = finderForm.querySelector('[data-ai-loading]');
        var timer = null;
        finderForm.addEventListener('submit', function () {
            if (!loading) return;
            var who = finderForm.elements.who.value.trim();
            loading.querySelector('[data-ai-title]').textContent =
                'Curating gifts for ' + (who ? who.charAt(0).toLowerCase() + who.slice(1) : 'them') + '…';
            var steps = loading.querySelectorAll('[data-ai-step]');
            var i = 0;
            function show() {
                steps.forEach(function (s, n) {
                    s.classList.toggle('is-done', n < i);
                    s.classList.toggle('is-active', n === i);
                });
            }
            show();
            timer = setInterval(function () { if (i < steps.length - 1) { i++; show(); } }, 1400);
            loading.hidden = false;
            var btn = finderForm.querySelector('button[type="submit"]');
            if (btn) btn.disabled = true;
            loading.scrollIntoView({ behavior: 'smooth', block: 'center' });
        });
        // Coming back with the Back button shows the form, not a frozen loader.
        window.addEventListener('pageshow', function () {
            if (timer) clearInterval(timer);
            if (loading) loading.hidden = true;
            var btn = finderForm.querySelector('button[type="submit"]');
            if (btn) btn.disabled = false;
        });
    }

    // Secret Santa reveal.
    document.querySelectorAll('[data-reveal]').forEach(function (box) {
        var btn = box.querySelector('[data-reveal-btn]');
        var body = box.querySelector('.reveal-body');
        if (!btn || !body) return;
        btn.addEventListener('click', function () {
            btn.setAttribute('aria-expanded', 'true');
            btn.hidden = true;
            body.hidden = false;
            box.classList.add('is-open');
            var link = body.querySelector('a');
            if (link) link.focus();
        });
    });

    // ------------------------------------------------------------------
    // Instant add / remove on wish lists. Forms marked data-add or
    // data-remove still work as plain form posts; with JavaScript they are
    // sent in the background and the page updates in place, with Undo.
    // ------------------------------------------------------------------

    function post(url, data) {
        return fetch(url, {
            method: 'POST',
            headers: { 'X-Requested-With': 'fetch', 'Accept': 'application/json' },
            body: new URLSearchParams(data),
            credentials: 'same-origin'
        }).then(function (res) {
            var type = res.headers.get('Content-Type') || '';
            if (!res.ok || type.indexOf('application/json') === -1) throw new Error('not json');
            return res.json();
        });
    }

    // A toast with optional action buttons/links: actions = [{label, onClick} | {label, href}]
    function actionToast(message, actions, isError) {
        var old = document.querySelector('.toast');
        if (old) old.remove();
        var el = document.createElement('div');
        el.className = 'toast toast-actions' + (isError ? ' toast-error' : '');
        el.setAttribute('role', isError ? 'alert' : 'status');
        var text = document.createElement('span');
        text.textContent = message;
        el.appendChild(text);
        (actions || []).forEach(function (a) {
            var b;
            if (a.href) {
                b = document.createElement('a');
                b.href = a.href;
            } else {
                b = document.createElement('button');
                b.type = 'button';
                b.addEventListener('click', function () {
                    el.remove();
                    a.onClick();
                });
            }
            b.className = 'toast-action';
            b.textContent = a.label;
            el.appendChild(b);
        });
        document.body.appendChild(el);
        var hide = setTimeout(function () { el.classList.add('is-hiding'); }, 10000);
        var gone = setTimeout(function () { el.remove(); }, 10500);
        el.addEventListener('mouseenter', function () { clearTimeout(hide); clearTimeout(gone); });
        el.addEventListener('mouseleave', function () {
            hide = setTimeout(function () { el.classList.add('is-hiding'); }, 2500);
            gone = setTimeout(function () { el.remove(); }, 3000);
        });
        return el;
    }

    // Keep the item counts and totals on /lists in step with the database.
    function updateListStats(r) {
        if (r.item_count === undefined) return;
        document.querySelectorAll('[data-list-stats="' + r.listId + '"]').forEach(function (el) {
            el.textContent = r.item_count + ' items, ' + r.totalText + ' total.';
        });
        document.querySelectorAll('[data-nav-count="' + r.listId + '"]').forEach(function (el) {
            el.textContent = r.item_count;
        });
    }

    // On /lists, show a newly added item in the table without reloading.
    function insertRow(listId, itemId) {
        var table = document.querySelector('[data-items="' + listId + '"]');
        if (!table) return Promise.resolve();
        return fetch('/lists/' + listId + '/items/' + itemId + '/row', { credentials: 'same-origin' })
            .then(function (res) { return res.ok ? res.text() : ''; })
            .then(function (html) {
                if (!html) return;
                var empty = table.querySelector('[data-items-empty]');
                if (empty) empty.remove();
                var wrap = document.createElement('div');
                wrap.innerHTML = html.trim();
                var row = wrap.firstElementChild;
                var header = table.querySelector('.items-headrow');
                table.insertBefore(row, header ? header.nextSibling : table.firstChild);
                row.classList.add('is-new');
                wireRemove(row.querySelector('form[data-remove]'));
            });
    }

    function removeRow(itemId) {
        var row = document.querySelector('[data-item-row="' + itemId + '"]');
        if (row) row.remove();
    }

    // Button state: "Add to list" or a green "Added". The "On <list>" line keeps
    // its space when hidden (is-off) so cards never jump. Pass mark = false to
    // leave that line alone, e.g. when only switching lists.
    function setAdded(form, added, listName, mark) {
        var btn = form.querySelector('[data-add-btn]');
        var scope = form.closest('.product, .add-result') || form;
        var line = scope.querySelector('[data-added-mark]');
        var nameEl = scope.querySelector('[data-added-list]');
        if (btn) {
            if (!btn.dataset.label) btn.dataset.label = btn.innerHTML;
            btn.innerHTML = added ? '&#10003; Added' : btn.dataset.label;
            btn.disabled = added;
            btn.classList.toggle('is-added', added);
        }
        if (line && mark !== false) {
            line.classList.toggle('is-off', !added);
            if (added && nameEl && listName) nameEl.textContent = listName;
        }
    }

    function undoAdd(form, r) {
        post('/lists/' + r.listId + '/items/' + r.itemId + '/delete', {}).then(function (u) {
            setAdded(form, false);
            removeRow(r.itemId);
            updateListStats(u);
            actionToast('Removed from ' + r.listName + '.');
        }).catch(function () {
            actionToast("Couldn't undo. Remove it from the list instead.", [], true);
        });
    }

    document.querySelectorAll('form[data-add]').forEach(function (form) {
        // Picking a different list or priority makes the button usable again.
        form.querySelectorAll('select, input[type="checkbox"]').forEach(function (input) {
            input.addEventListener('change', function () {
                var btn = form.querySelector('[data-add-btn]');
                if (btn && btn.classList.contains('is-added') && input.tagName === 'SELECT') setAdded(form, false, null, false);
            });
        });

        form.addEventListener('submit', function (e) {
            e.preventDefault();
            var btn = form.querySelector('[data-add-btn]');
            if (btn && btn.disabled) return;
            if (btn) {
                if (!btn.dataset.label) btn.dataset.label = btn.innerHTML;
                btn.disabled = true;
                btn.textContent = 'Adding…';
            }
            var data = new FormData(form);
            post(form.action, data).then(function (r) {
                if (r.status === 'added') {
                    setAdded(form, true, r.listName);
                    updateListStats(r);
                    insertRow(r.listId, r.itemId);
                    var actions = [{ label: 'Undo', onClick: function () { undoAdd(form, r); } }];
                    if (!document.querySelector('[data-items="' + r.listId + '"]')) {
                        actions.push({ label: 'View list', href: '/lists?id=' + r.listId });
                    }
                    actionToast(r.message, actions);
                } else if (r.status === 'duplicate') {
                    setAdded(form, true, r.listName);
                    actionToast(r.message, [{ label: 'View list', href: '/lists?id=' + r.listId }], true);
                } else {
                    setAdded(form, false);
                    actionToast(r.message || "Couldn't add that item.", [], true);
                }
            }).catch(function () {
                // Fall back to a normal form post (e.g. the session expired).
                form.submit();
            });
        });
    });

    // Instant remove on /lists, with Undo that puts the item back.
    function wireRemove(form) {
        if (!form || form.dataset.wired) return;
        form.dataset.wired = '1';
        form.addEventListener('submit', function (e) {
            e.preventDefault();
            var row = form.closest('[data-item-row]');
            var parts = form.action.match(/\/lists\/(\d+)\/items\/(\d+)\/delete/);
            if (!parts) { form.submit(); return; }
            var listId = parts[1];
            if (row) row.classList.add('is-leaving');
            post(form.action, {}).then(function (r) {
                if (r.status !== 'removed') {
                    if (row) row.classList.remove('is-leaving');
                    actionToast(r.message, [], true);
                    return;
                }
                if (row) row.remove();
                updateListStats(r);
                actionToast('Removed ' + shorten(r.productName) + '.', [{
                    label: 'Undo',
                    onClick: function () {
                        post('/lists/items', {
                            productId: r.productId, listId: listId,
                            priority: r.priority, note: r.note || ''
                        }).then(function (a) {
                            if (a.status === 'added') {
                                updateListStats(a);
                                insertRow(a.listId, a.itemId);
                                document.querySelectorAll('form[data-add] input[name="productId"][value="' + r.productId + '"]')
                                    .forEach(function (input) { setAdded(input.form, true, a.listName); });
                                actionToast('Put back on ' + a.listName + '.');
                            } else {
                                actionToast(a.message, [], true);
                            }
                        });
                    }
                }]);
                // The search results above may list the same product: let it be added again.
                document.querySelectorAll('form[data-add] input[name="productId"][value="' + r.productId + '"]')
                    .forEach(function (input) { setAdded(input.form, false); });
            }).catch(function () { form.submit(); });
        });
    }
    document.querySelectorAll('form[data-remove]').forEach(wireRemove);

    function shorten(name) {
        if (!name) return 'item';
        return name.length > 48 ? name.slice(0, 45).trim() + '…' : name;
    }
})();
