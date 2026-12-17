$(document).ready(function() {
    var DEMO_EMAIL = 'nguyenhoangphuongnhu12@gmail.com';

    // ===================== Tien ich chung =====================
    function showFeedback(xhr, fallback, ok) {
        var msg = fallback;
        if (xhr && xhr.responseJSON) {
            msg = xhr.responseJSON.description || xhr.responseJSON.detail || fallback;
            if (xhr.status === 400 && xhr.responseJSON.detail) msg = xhr.responseJSON.detail;
        }
        // .text() thay vi .html() de tranh XSS
        $('#feedback').toggleClass('success', !!ok).text(msg);
    }
    function clearFeedback() { $('#feedback').removeClass('success').text(''); }
    function setLoading($btn, on) { $btn.toggleClass('loading', on).prop('disabled', on); }

    function authHeader(xhr) {
        if (localStorage.token) {
            xhr.setRequestHeader('Authorization', 'Bearer ' + localStorage.token);
        }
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

    // base64url <-> JSON (chi de HIEN THI / tao token gia mao; verify chu ky la viec cua server)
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

    // =====================================================================
    // TRANG PROFILE (slide 33: chi goi /users/me o trang nay)
    // =====================================================================
    if ($('#profile').length) {
        var currentEmail = null;
        var tokenTimer = null;

        $.ajax({
            type: 'GET',
            url: '/users/me',
            dataType: 'json',
            contentType: "application/json; charset=utf-8",
            beforeSend: authHeader,
            success: function(data) {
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
                loadUsers();
            },
            // Sua loi slide: khai bao tham so e
            error: function(e) {
                showFeedback(e, "Bạn chưa đăng nhập hoặc phiên đã hết hạn. Đang chuyển về trang đăng nhập…");
                localStorage.removeItem('token');
                setTimeout(function() { window.location.href = "/login"; }, 1800);
            }
        });

        renderToken();

        // ----- Danh sach nguoi dung: GET /users -----
        function loadUsers() {
            $('#usersBody').html('<tr><td colspan="4" class="muted center">Đang tải…</td></tr>');
            $.ajax({
                type: 'GET',
                url: '/users',
                dataType: 'json',
                beforeSend: authHeader,
                success: function(list) {
                    var $body = $('#usersBody').empty();
                    if (!list.length) {
                        $body.append($('<tr>').append($('<td colspan="4" class="muted center">').text('Chưa có người dùng')));
                        return;
                    }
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
                },
                error: function(e) {
                    $('#usersBody').empty().append($('<tr>').append(
                        $('<td colspan="4" class="muted center">').text('Không tải được danh sách (HTTP ' + e.status + ')')));
                }
            });
        }
        $('#reloadUsers').click(loadUsers);

        // ----- The access token: dem nguoc + giai ma -----
        function renderToken() {
            if (tokenTimer) clearInterval(tokenTimer);
            var token = localStorage.token;
            var parts = token ? token.split('.') : [];
            if (parts.length !== 3) {
                $('#tk-raw').text('(không có token)');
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
            $('#tk-decoded').text('// HEADER\n' + JSON.stringify(header, null, 2)
                + '\n\n// PAYLOAD\n' + JSON.stringify(payload, null, 2));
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

        // =================== BANG KIEM THU API (slide 28–32) ===================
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
        // Ve code co so dong giong Postman (moi dong: so thu tu + noi dung da escape/to mau)
        function renderLines(htmlLines) {
            var $box = $('#resBody').empty();
            htmlLines.forEach(function(line, i) {
                $box.append('<div class="ln"><span class="n">' + (i + 1) + '</span><span class="c">' + (line || ' ') + '</span></div>');
            });
        }

        // Gui request va tra ve Promise {status, text, json, headers, ms}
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
                        try { json = xhr.responseText ? JSON.parse(xhr.responseText) : null; } catch (err) { /* khong phai JSON */ }
                        resolve({ status: xhr.status, text: xhr.responseText || '', json: json,
                                  headers: xhr.getAllResponseHeaders() || '',
                                  ms: Math.round(performance.now() - started) });
                    }
                });
            });
        }

        // Hien thi request + response len khung kieu Postman
        function show(method, url, token, res, extraMeta, expected) {
            var code = res.status || 0;

            // --- phan request (giong thanh URL + tab Authorization cua Postman) ---
            $('#pmMethod').val(method);
            $('#pmUrl').val(url);
            $('#pmTitle').text(location.origin + url);
            $('#pmAuth').val(token ? 'bearer' : 'none');
            $('#pmToken').val(token || '').prop('disabled', !token);

            // --- thanh trang thai: 401 Unauthorized · 34 ms · 614 B ---
            $('#resStatus').attr('class', 'pm-pill ' + statusClass(code))
                .text(code ? code + ' ' + (REASON[code] || '') : 'Network Error');
            $('#resMs').text(res.ms + ' ms');
            $('#resSize').text(fmtSize(new TextEncoder().encode(res.text).length));
            $('#resReq').text(method + ' ' + url);

            var meta = '';
            if (expected) {
                var pass = expected.indexOf(code) >= 0;
                meta += 'Kỳ vọng <code>' + expected.join(' / ') + '</code> → <span class="' + (pass ? 'ok' : 'bad') + '">'
                     + (pass ? 'ĐÚNG' : 'KHÁC') + '</span>';
            }
            // extraMeta (giai thich chi tiet) khong hien de giao dien gon; chi ghi chu ngan khi endpoint chua co
            if (code === 404 && /^\/auth\//.test(url)) {
                meta += (meta ? ' &nbsp;·&nbsp; ' : '') + 'Chỉ có ở nhánh <code>bai3</code>';
            }
            $('#resMeta').html(meta);

            lastRes = res;
            $('#resHeaderCount').text('(' + res.headers.trim().split(/\r?\n/).filter(Boolean).length + ')');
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
                renderLines(body ? highlightJson(body).split('\n') : ['<span class="j-cmt">(response rỗng)</span>']);
            }
        }

        var tests = {
            'me': function() {
                return call('GET', '/users/me', localStorage.token).then(function(r) {
                    show('GET', '/users/me', localStorage.token, r, null, [200]);
                });
            },
            'users': function() {
                return call('GET', '/users', localStorage.token).then(function(r) {
                    show('GET', '/users', localStorage.token, r, null, [200]);
                });
            },
            'me-noauth': function() {
                return call('GET', '/users/me', null).then(function(r) {
                    show('GET', '/users/me', null, r, 'Không gửi header Authorization → Spring Security từ chối (slide 29).', [403]);
                });
            },
            'malformed': function() {
                return call('GET', '/users/me', 'dfdfdfdfd').then(function(r) {
                    show('GET', '/users/me', 'dfdfdfdfd', r, 'Slide 31 trả 500 cho trường hợp này; bản sửa trả 401.', [401]);
                });
            },
            'badsig': function() {
                var t = localStorage.token || 'a.b.c';
                var last = t.slice(-5) === 'AAAAA' ? 'BBBBB' : 'AAAAA';
                var forged = t.slice(0, -5) + last;
                return call('GET', '/users/me', forged).then(function(r) {
                    show('GET', '/users/me', forged, r, 'Đã sửa 5 ký tự cuối của phần signature.', [401]);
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
                    show('GET', '/users/me', forged, r,
                        'payload.exp = ' + escapeHtml(new Date(payload.exp * 1000).toLocaleString('vi-VN'))
                        + ' (giữ nguyên chữ ký cũ → chữ ký không còn khớp).', [401]);
                });
            },
            'refresh': function() {
                return call('POST', '/auth/refresh', null).then(function(r) {
                    var extra = 'Refresh token gửi tự động qua cookie HttpOnly (JS không đọc được).';
                    if (r.status === 200 && r.json && r.json.token) {
                        localStorage.token = r.json.token;
                        renderToken();
                        extra += ' Đã thay access token mới vào localStorage.';
                    }
                    show('POST', '/auth/refresh', null, r, extra, [200]);
                });
            },
            'revoked': function() {
                var old = localStorage.token;
                return call('POST', '/auth/logout', old).then(function(r1) {
                    if (r1.status === 404 || r1.status >= 500) {
                        show('POST', '/auth/logout', old, r1, 'Bước 1 thất bại nên không kiểm tra tiếp được.', [200, 204]);
                        return;
                    }
                    return call('GET', '/users/me', old).then(function(r2) {
                        show('GET', '/users/me', old, r2,
                            'Bước 1: POST /auth/logout → ' + r1.status + '. Bước 2: dùng lại token cũ (jti đã vào blacklist).', [401]);
                        localStorage.removeItem('token');
                        showFeedback(null, 'Phiên hiện tại đã bị thu hồi – hãy đăng nhập lại để tiếp tục thử.');
                    });
                });
            },
            'logout-all': function() {
                return call('POST', '/auth/logout-all', localStorage.token).then(function(r) {
                    show('POST', '/auth/logout-all', localStorage.token, r, null, [200, 204]);
                    if (r.status >= 200 && r.status < 300) {
                        localStorage.removeItem('token');
                        showFeedback(null, 'Đã đăng xuất mọi thiết bị. Đang chuyển về trang đăng nhập…', true);
                        setTimeout(function() { window.location.href = '/login'; }, 2500);
                    }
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
            $('#resReq').text('Bấm một nút bên trái hoặc nút Send');
            $('#resMeta').empty();
            $('#resBody').html('<div class="ln"><span class="n">1</span><span class="c j-cmt">// Response sẽ hiển thị ở đây</span></div>');
            $('#history').empty();
        }
        $('#clearRes').click(resetViewer);

        // Tab Body / Headers cua response
        $('.pm-restabs button').click(function() {
            $('.pm-restabs button').removeClass('active');
            $(this).addClass('active');
            renderView($(this).data('view'));
        });

        // Gui request tu do giong Postman: tu go URL / token roi bam Send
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
            // Chi cho goi API cung origin (duong dan bat dau bang "/") de tranh gui token ra ngoai
            if (!/^\/(?!\/)/.test(url)) {
                $('#resMeta').html('URL phải là đường dẫn trong ứng dụng, bắt đầu bằng <code>/</code> (vd. <code>/users/me</code>).');
                return;
            }
            var token = $('#pmAuth').val() === 'bearer' ? $.trim($('#pmToken').val()) : null;
            var $b = $(this).prop('disabled', true);
            call(method, url, token || null).then(function(r) {
                show(method, url, token || null, r, null, null);
            }).finally(function() { $b.prop('disabled', false); });
        });
        $('#pmUrl, #pmToken').on('keydown', function(e) { if (e.key === 'Enter') $('#pmSend').click(); });
    }

    // Ham dang xuat
    $('#logout').click(function() {
        localStorage.removeItem('token');
        window.location.href = "/login";
    });

    // =====================================================================
    // TRANG DANG NHAP
    // =====================================================================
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
        showFeedback(null, 'Đã điền email demo – nhập mật khẩu (xem README) rồi bấm Đăng nhập.', true);
    });

    // Ham Login (slide 33)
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

    // Dang ky: POST /auth/signup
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

    // Nhan Enter de gui form
    $('#loginForm input').on('keydown', function(e) { if (e.key === 'Enter') $('#Login').click(); });
    $('#signupForm input').on('keydown', function(e) { if (e.key === 'Enter') $('#Signup').click(); });
});
