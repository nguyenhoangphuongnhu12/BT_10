$(document).ready(function() {
    var DEMO_EMAIL = 'nguyenhoangphuongnhu12@gmail.com';

    function showFeedback(xhr, fallback, ok) {
        var msg = fallback;
        if (xhr && xhr.responseJSON) {
            msg = xhr.responseJSON.description || xhr.responseJSON.detail || fallback;
            if (xhr.status === 400 && xhr.responseJSON.detail) msg = xhr.responseJSON.detail;
        }
        $('#feedback').toggleClass('success', !!ok).text(msg);
    }
    function clearFeedback() { $('#feedback').removeClass('success').text(''); }
    function setLoading($btn, on) { $btn.toggleClass('loading', on).prop('disabled', on); }

    function request(method, url, token) {
        return new Promise(function(resolve, reject) {
            $.ajax({
                type: method,
                url: url,
                dataType: 'json',
                beforeSend: function(xhr) {
                    if (token) xhr.setRequestHeader('Authorization', 'Bearer ' + token);
                }
            }).done(resolve).fail(reject);
        });
    }

    var refreshQueue = Promise.resolve();
    function withRefreshLock(task) {
        if (navigator.locks) return navigator.locks.request('bt10-refresh', task);
        var result = refreshQueue.then(task);
        refreshQueue = result.catch(function() {});
        return result;
    }
    function saveToken(token) {
        localStorage.token = token;
        $(document).trigger('tokenchange');
    }
    function refreshAccessToken(failedToken) {
        return withRefreshLock(function() {
            if (localStorage.token && localStorage.token !== failedToken) return localStorage.token;
            return request('POST', '/auth/refresh').then(function(data) {
                saveToken(data.token);
                return data.token;
            });
        });
    }
    function needsRefresh(status, token) {
        return status === 401 || (status === 403 && !token);
    }
    function api(url) {
        var token = localStorage.token;
        return request('GET', url, token).catch(function(e) {
            if (!needsRefresh(e.status, token)) throw e;
            return refreshAccessToken(token).then(function(newToken) {
                return request('GET', url, newToken);
            });
        });
    }
    function fmtDate(v) {
        if (!v) return '—';
        var d = new Date(v);
        return isNaN(d) ? '—' : d.toLocaleString('vi-VN');
    }
    function pad(n) { return String(n).padStart(2, '0'); }
    function escapeHtml(s) {
        return String(s).replace(/[&<>"']/g, function(c) {
            return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
        });
    }

    function decodePart(part) {
        var b64 = part.replace(/-/g, '+').replace(/_/g, '/');
        while (b64.length % 4) b64 += '=';
        var bytes = Uint8Array.from(atob(b64), function(c) { return c.charCodeAt(0); });
        return JSON.parse(new TextDecoder().decode(bytes));
    }
    function encodePart(obj) {
        var bytes = new TextEncoder().encode(JSON.stringify(obj));
        var bin = '';
        bytes.forEach(function(b) { bin += String.fromCharCode(b); });
        return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    }

    if ($('#profile').length) {
        var currentEmail = null;
        var tokenTimer = null;

        api('/users/me').then(function(data) {
            currentEmail = data.email;
            var img = data.images || '/images/avatar.svg';
            $('#profile').removeClass('skeleton').text(data.fullName);
            $('#images').attr('src', img);
            $('#chipAvatar').attr('src', img);
            $('#chipName').text(data.fullName);
            $('#pf-email').text(data.email);
            $('#pf-id').text('#' + data.id);
            $('#pf-created').text(fmtDate(data.createdAt));
            $('#pf-updated').text(fmtDate(data.updatedAt));
            $('#pmToken').val(localStorage.token);
            loadUsers();
        }).catch(function(e) {
            if (e.status === 401 || e.status === 403) {
                endSession('Phiên đăng nhập đã hết hạn. Đang chuyển về trang đăng nhập…');
            } else {
                showFeedback(null, 'Không kết nối được máy chủ. Vui lòng thử lại.');
            }
        });

        renderToken();
        $(document).on('tokenchange', renderToken);
        $(window).on('storage', function(e) {
            if (e.originalEvent.key !== 'token') return;
            if (localStorage.token) renderToken();
            else window.location.href = '/login';
        });

        function showSessionEnded(message) {
            localStorage.removeItem('token');
            renderToken();
            showFeedback(null, message);
            $('#feedback').append($('<a href="/login" class="btn-mini">').text('Đăng nhập lại'));
        }
        function endSession(message) {
            localStorage.removeItem('token');
            showFeedback(null, message);
            setTimeout(function() { window.location.href = '/login'; }, 2500);
        }

        function loadUsers() {
            $('#usersBody').html('<tr><td colspan="4" class="muted center">Đang tải…</td></tr>');
            api('/users').then(function(list) {
                var $body = $('#usersBody').empty();
                list.forEach(function(u, i) {
                    var $user = $('<div class="u-cell">')
                        .append($('<img alt="">').attr('src', u.images || '/images/avatar.svg'))
                        .append($('<span>').text(u.fullName));
                    if (u.email === currentEmail) $user.append($('<span class="you">').text('Bạn'));
                    $('<tr>').toggleClass('me', u.email === currentEmail)
                        .append($('<td>').text(i + 1))
                        .append($('<td>').append($user))
                        .append($('<td>').text(u.email))
                        .append($('<td>').text(fmtDate(u.createdAt)))
                        .appendTo($body);
                });
            }).catch(function() {
                $('#usersBody').empty().append($('<tr>').append(
                    $('<td colspan="4" class="muted center">').text('Không tải được danh sách')));
            });
        }
        $('#reloadUsers').click(loadUsers);

        function renderToken() {
            if (tokenTimer) clearInterval(tokenTimer);
            var token = localStorage.token;
            var parts = token ? token.split('.') : [];
            if (parts.length !== 3) {
                $('#tk-raw').text('—');
                $('#tk-remaining').text('00:00:00');
                $('#tk-bar').css('width', '0%');
                $('.countdown').removeClass('warn').addClass('expired');
                $('#tk-status').attr('class', 'badge bad').text('Đã thu hồi');
                return;
            }
            $('#tk-raw').empty()
                .append($('<span class="tk-h">').text(parts[0])).append('.')
                .append($('<span class="tk-p">').text(parts[1])).append('.')
                .append($('<span class="tk-s">').text(parts[2]));

            var header, payload;
            try {
                header = decodePart(parts[0]);
                payload = decodePart(parts[1]);
            } catch (err) {
                return;
            }
            $('#tk-alg').text(header.alg || '—');
            $('#tk-sub').text(payload.sub || '—');
            $('#tk-iat').text(payload.iat ? fmtDate(payload.iat * 1000) : '—');
            $('#tk-exp').text(payload.exp ? fmtDate(payload.exp * 1000) : '—');
            $('#tk-decoded').text('Header\n' + JSON.stringify(header, null, 2)
                + '\n\nPayload\n' + JSON.stringify(payload, null, 2));
            if (!payload.exp) return;

            var total = (payload.exp - (payload.iat || payload.exp - 3600)) * 1000;
            function tick() {
                var left = payload.exp * 1000 - Date.now();
                var $cd = $('.countdown');
                if (left <= 0) {
                    $('#tk-remaining').text('00:00:00');
                    $('#tk-bar').css('width', '0%');
                    $cd.removeClass('warn').addClass('expired');
                    $('#tk-status').attr('class', 'badge bad').text('Đã hết hạn');
                    clearInterval(tokenTimer);
                    return;
                }
                var s = Math.floor(left / 1000);
                $('#tk-remaining').text(pad(Math.floor(s / 3600)) + ':' + pad(Math.floor(s % 3600 / 60)) + ':' + pad(s % 60));
                $('#tk-bar').css('width', Math.max(0, Math.min(100, left / total * 100)) + '%');
                var warn = left < 5 * 60 * 1000;
                $cd.removeClass('expired').toggleClass('warn', warn);
                $('#tk-status').attr('class', 'badge ' + (warn ? 'warn' : 'ok')).text(warn ? 'Sắp hết hạn' : 'Còn hiệu lực');
            }
            tokenTimer = setInterval(tick, 1000);
            tick();
        }

        $('#copyToken').click(function() {
            var $b = $(this);
            navigator.clipboard.writeText(localStorage.token || '').then(function() {
                $b.text('Đã chép ✓');
                setTimeout(function() { $b.text('Sao chép'); }, 1500);
            });
        });

        var REASON = { 200: 'OK', 204: 'No Content', 400: 'Bad Request', 401: 'Unauthorized', 403: 'Forbidden',
                       404: 'Not Found', 405: 'Method Not Allowed', 409: 'Conflict', 500: 'Internal Server Error' };
        var lastRes = null;

        function highlightJson(text) {
            var html = escapeHtml(text);
            return html.replace(/(&quot;(?:[^&]|&(?!quot;))*?&quot;)(\s*:)?|\b(true|false|null)\b|-?\b\d+(?:\.\d+)?\b/g,
                function(m, str, colon, lit) {
                    if (str) return colon ? '<span class="j-key">' + str + '</span>' + colon : '<span class="j-str">' + str + '</span>';
                    if (lit) return '<span class="j-bool">' + m + '</span>';
                    return '<span class="j-num">' + m + '</span>';
                });
        }
        function statusClass(code) {
            if (code >= 200 && code < 300) return 's2';
            if (code === 403) return 's403';
            if (code === 404) return 's404';
            if (code >= 500) return 's5';
            return 's4';
        }
        function fmtSize(bytes) {
            return bytes < 1024 ? bytes + ' B' : (bytes / 1024).toFixed(2) + ' KB';
        }
        function renderLines(htmlLines) {
            var $box = $('#resBody').empty();
            htmlLines.forEach(function(line, i) {
                $box.append('<div class="ln"><span class="n">' + (i + 1) + '</span><span class="c">' + (line || ' ') + '</span></div>');
            });
        }

        function call(method, url, token) {
            var started = performance.now();
            return new Promise(function(resolve) {
                $.ajax({
                    type: method,
                    url: url,
                    contentType: 'application/json; charset=utf-8',
                    dataType: 'text',
                    beforeSend: function(xhr) {
                        if (token) xhr.setRequestHeader('Authorization', 'Bearer ' + token);
                    },
                    complete: function(xhr) {
                        var json = null;
                        try { json = xhr.responseText ? JSON.parse(xhr.responseText) : null; } catch (err) { json = null; }
                        resolve({ status: xhr.status, text: xhr.responseText || '', json: json,
                                  headers: xhr.getAllResponseHeaders() || '',
                                  ms: Math.round(performance.now() - started) });
                    }
                });
            });
        }

        function show(method, url, token, res) {
            var code = res.status || 0;

            $('#pmMethod').val(method);
            $('#pmUrl').val(url);
            $('#pmTitle').text(location.origin + url);
            $('#pmAuth').val(token ? 'bearer' : 'none');
            $('#pmToken').val(token || '').prop('disabled', !token);

            $('#resStatus').attr('class', 'pm-pill ' + statusClass(code))
                .text(code ? code + ' ' + (REASON[code] || '') : 'Network Error');
            $('#resMs').text(res.ms + ' ms');
            $('#resSize').text(fmtSize(new TextEncoder().encode(res.text).length));
            $('#resReq').text(method + ' ' + url);

            $('#resMeta').empty();

            lastRes = res;
            $('#resHeaderCount').text(res.headers.trim().split(/\r?\n/).filter(Boolean).length);
            renderView($('.pm-restabs .active').data('view'));

            $('<span>').addClass(code >= 200 && code < 300 ? 'ok' : 'bad')
                .text(method + ' ' + url + ' → ' + code).prependTo('#history');
            $('#history span').slice(8).remove();
        }

        function renderView(view) {
            if (!lastRes) return;
            if (view === 'headers') {
                renderLines(lastRes.headers.trim().split(/\r?\n/).filter(Boolean).map(function(h) {
                    var i = h.indexOf(':');
                    return '<span class="hdr-k">' + escapeHtml(h.slice(0, i)) + '</span>' + escapeHtml(h.slice(i));
                }));
            } else {
                var body = lastRes.json !== null ? JSON.stringify(lastRes.json, null, 2) : (lastRes.text || '');
                renderLines(body ? highlightJson(body).split('\n') : []);
            }
        }

        function callAndShow(method, url, token) {
            return call(method, url, token).then(function(r) {
                show(method, url, token, r);
                return r;
            });
        }
        function getWithMyToken(url) {
            var token = localStorage.token;
            return call('GET', url, token).then(function(r) {
                if (!needsRefresh(r.status, token)) return show('GET', url, token, r);
                return refreshAccessToken(token).then(function(newToken) {
                    return callAndShow('GET', url, newToken);
                }, function() {
                    show('GET', url, token, r);
                });
            });
        }

        var tests = {
            'me': function() { return getWithMyToken('/users/me'); },
            'users': function() { return getWithMyToken('/users'); },
            'me-noauth': function() {
                return call('GET', '/users/me', null).then(function(r) {
                    show('GET', '/users/me', null, r);
                });
            },
            'malformed': function() {
                return call('GET', '/users/me', 'dfdfdfdfd').then(function(r) {
                    show('GET', '/users/me', 'dfdfdfdfd', r);
                });
            },
            'badsig': function() {
                var t = localStorage.token || 'a.b.c';
                var last = t.slice(-5) === 'AAAAA' ? 'BBBBB' : 'AAAAA';
                var forged = t.slice(0, -5) + last;
                return call('GET', '/users/me', forged).then(function(r) {
                    show('GET', '/users/me', forged, r);
                });
            },
            'forged-exp': function() {
                var parts = (localStorage.token || '').split('.');
                if (parts.length !== 3) return Promise.resolve();
                var payload = decodePart(parts[1]);
                var now = Math.floor(Date.now() / 1000);
                payload.exp = now - 3600;
                payload.iat = now - 7200;
                var forged = parts[0] + '.' + encodePart(payload) + '.' + parts[2];
                return call('GET', '/users/me', forged).then(function(r) {
                    show('GET', '/users/me', forged, r);
                });
            },
            'refresh': function() {
                return withRefreshLock(function() {
                    return call('POST', '/auth/refresh', null).then(function(r) {
                        if (r.status === 200) saveToken(r.json.token);
                        show('POST', '/auth/refresh', null, r);
                        if (r.status === 401) showSessionEnded('Phiên đăng nhập đã kết thúc.');
                    });
                });
            },
            'revoked': function() {
                var old = localStorage.token;
                return withRefreshLock(function() { return call('POST', '/auth/logout', old); }).then(function(r) {
                    if (r.status !== 204) return show('POST', '/auth/logout', old, r);
                    showSessionEnded('Phiên đăng nhập đã được thu hồi.');
                    return callAndShow('GET', '/users/me', old);
                });
            },
            'logout-all': function() {
                return withRefreshLock(function() {
                    return callAndShow('POST', '/auth/logout-all', localStorage.token);
                }).then(function(r) {
                    if (r.status === 204) showSessionEnded('Đã đăng xuất khỏi tất cả thiết bị.');
                });
            }
        };

        $('.test-btn').click(function() {
            var $b = $(this);
            var fn = tests[$b.data('test')];
            if (!fn) return;
            $b.addClass('running');
            fn().finally(function() { $b.removeClass('running'); });
        });
        function resetViewer() {
            lastRes = null;
            $('#resStatus').attr('class', 'pm-pill').text('—');
            $('#resMs, #resSize, #resHeaderCount').text('');
            $('#resReq').text('');
            $('#resMeta').empty();
            $('#resBody').empty();
            $('#history').empty();
        }
        $('#clearRes').click(resetViewer);

        $('.pm-restabs button').click(function() {
            $('.pm-restabs button').removeClass('active');
            $(this).addClass('active');
            renderView($(this).data('view'));
        });

        $('#pmToken').val(localStorage.token || '');
        $('#pmAuth').change(function() {
            $('#pmToken').prop('disabled', $(this).val() === 'none');
        });
        $('#pmUrl').on('input', function() {
            $('#pmTitle').text(location.origin + ($(this).val() || '/'));
        });
        $('#pmUseMine').click(function() {
            $('#pmAuth').val('bearer');
            $('#pmToken').prop('disabled', false).val(localStorage.token || '');
        });
        $('#pmSend').click(function() {
            var method = $('#pmMethod').val();
            var url = $.trim($('#pmUrl').val());
            if (!/^\/(?!\/)/.test(url)) {
                $('#resMeta').text('URL không hợp lệ');
                return;
            }
            var token = $('#pmAuth').val() === 'bearer' ? $.trim($('#pmToken').val()) : null;
            var $b = $(this).prop('disabled', true);
            call(method, url, token || null).then(function(r) {
                show(method, url, token || null, r);
            }).finally(function() { $b.prop('disabled', false); });
        });
        $('#pmUrl, #pmToken').on('keydown', function(e) { if (e.key === 'Enter') $('#pmSend').click(); });
    }

    $('#logout').click(function() {
        var $btn = $(this).prop('disabled', true);
        withRefreshLock(function() {
            return request('POST', '/auth/logout', localStorage.token);
        }).then(function() {
            localStorage.removeItem('token');
            window.location.href = '/login';
        }).catch(function() {
            $btn.prop('disabled', false);
            showFeedback(null, 'Đăng xuất thất bại. Vui lòng thử lại.');
        });
    });

    $('.tab').click(function() {
        var tab = $(this).data('tab');
        $('.tab').removeClass('active');
        $(this).addClass('active');
        $('#loginForm').toggleClass('hidden', tab !== 'login');
        $('#signupForm').toggleClass('hidden', tab !== 'signup');
        clearFeedback();
    });

    $('.toggle-pw').click(function() {
        var $input = $('#' + $(this).data('target'));
        var show = $input.attr('type') === 'password';
        $input.attr('type', show ? 'text' : 'password');
        $(this).text(show ? 'Ẩn' : 'Hiện');
    });

    $('#fillDemo').click(function() {
        $('#email').val(DEMO_EMAIL);
        $('#password').val('').focus();
        clearFeedback();
    });

    $('#Login').click(function() {
        var $btn = $(this);
        var email = document.getElementById('email').value.trim();
        var password = document.getElementById('password').value;
        if (!email || !password) {
            showFeedback(null, 'Vui lòng nhập email và mật khẩu.');
            return;
        }
        var basicInfo = JSON.stringify({
            email: email,
            password: password
        });
        setLoading($btn, true);
        clearFeedback();
        $.ajax({
            type: "POST",
            url: "/auth/login",
            dataType: 'json',
            contentType: "application/json; charset=utf-8",
            data: basicInfo,
            success: function(data) {
                localStorage.token = data.token;
                window.location.href = "/user/profile";
            },
            error: function(e) {
                setLoading($btn, false);
                if (e.status === 401) showFeedback(null, 'Sai email hoặc mật khẩu.');
                else showFeedback(e, 'Đăng nhập thất bại.');
            }
        });
    });

    $('#Signup').click(function() {
        var $btn = $(this);
        var body = {
            fullName: $('#su-name').val().trim(),
            email: $('#su-email').val().trim(),
            password: $('#su-password').val()
        };
        if (!body.fullName || !body.email || !body.password) {
            showFeedback(null, 'Vui lòng nhập đủ họ tên, email và mật khẩu.');
            return;
        }
        setLoading($btn, true);
        clearFeedback();
        $.ajax({
            type: 'POST',
            url: '/auth/signup',
            dataType: 'json',
            contentType: 'application/json; charset=utf-8',
            data: JSON.stringify(body),
            success: function(user) {
                setLoading($btn, false);
                $('.tab[data-tab="login"]').click();
                $('#email').val(user.email);
                $('#password').val('').focus();
                showFeedback(null, 'Đăng ký thành công! Hãy đăng nhập.', true);
            },
            error: function(e) {
                setLoading($btn, false);
                if (e.status === 409) showFeedback(null, 'Email này đã được đăng ký.');
                else showFeedback(e, 'Đăng ký thất bại.');
            }
        });
    });

    $('#loginForm input').on('keydown', function(e) { if (e.key === 'Enter') $('#Login').click(); });
    $('#signupForm input').on('keydown', function(e) { if (e.key === 'Enter') $('#Signup').click(); });
});
