var I18N_LANG_KEY = 'tvbox_web_lang';
var I18N_DICT = {
    'TVBox . 搜索': { 'zh-Hant': 'TVBox . 搜尋', 'en': 'TVBox · Search' },
    '请输入搜索的关键字...': { 'zh-Hant': '請輸入搜尋的關鍵字...', 'en': 'Enter a search keyword...' },
    '搜索': { 'zh-Hant': '搜尋', 'en': 'Search' },
    'TVBox . 推送': { 'zh-Hant': 'TVBox . 推送', 'en': 'TVBox · Push' },
    '请输入需要推送播放的地址...': { 'zh-Hant': '請輸入需要推送播放的位址...', 'en': 'Enter the video URL to push...' },
    '推送': { 'zh-Hant': '推送', 'en': 'Push' },
    '清空': { 'zh-Hant': '清空', 'en': 'Clear' },
    '支持格式': { 'zh-Hant': '支援格式', 'en': 'Supported formats' },
    '直链播放': { 'zh-Hant': '直連播放', 'en': 'Direct link' },
    'http/https .m3u8 .mp4 .flv .ts .mkv 等': { 'zh-Hant': 'http/https .m3u8 .mp4 .flv .ts .mkv 等', 'en': 'http/https .m3u8 .mp4 .flv .ts .mkv, etc.' },
    '磁力/解析': { 'zh-Hant': '磁力/解析', 'en': 'Magnet / Parse' },
    'magnet、push://（需站点中有支持 push_agent 的站点）': { 'zh-Hant': 'magnet、push://（需站點中有支援 push_agent 的站點）', 'en': 'magnet, push:// (requires a source with push_agent)' },
    'push://b64:base64编码后的地址': { 'zh-Hant': 'push://b64:base64編碼後的位址', 'en': 'push://b64:base64-encoded address' },
    '提示：push_agent 是指站点中用于解析磁力、网盘分享页等非直链地址的源, 例如：手机/推送,远程推送这类名称的分类选项': { 'zh-Hant': '提示：push_agent 是指站點中用於解析磁力、網盤分享頁等非直連位址的源, 例如：手機/推送,遠端推送這類名稱的分類選項', 'en': 'Tip: push_agent is a source used to resolve non-direct URLs such as magnets and cloud drive share pages, e.g. categories named Phone/Push or Remote Push' },
    'TVBox . 订阅': { 'zh-Hant': 'TVBox . 訂閱', 'en': 'TVBox · Subscription' },
    '1. 请输入订阅地址': { 'zh-Hant': '1. 請輸入訂閱位址', 'en': '1. Enter subscription URL' },
    '确定': { 'zh-Hant': '確定', 'en': 'OK' },
    '2. 请输入直播源地址 (optional)': { 'zh-Hant': '2. 請輸入直播源位址 (optional)', 'en': '2. Enter live source URL (optional)' },
    '3. 请输入直播EPG地址 (optional)': { 'zh-Hant': '3. 請輸入直播 EPG 位址 (optional)', 'en': '3. Enter EPG URL (optional)' },
    '提交全部并重载': { 'zh-Hant': '提交全部並重載', 'en': 'Apply All & Reload' },
    '各输入框后的"确定"仅同步推送到编辑框；点击"提交全部并重载"按钮统一应用和保存并立即重载。': { 'zh-Hant': '各輸入欄位後的"確定"僅同步推送至編輯框；點擊"提交全部並重載"按鈕統一應用並儲存且立即重載。', 'en': '"OK" after each field only syncs to the edit box; "Apply All & Reload" applies, saves, and reloads immediately.' },
    '本地文件': { 'zh-Hant': '本機檔案', 'en': 'Local Files' },
    '上传文件': { 'zh-Hant': '上傳檔案', 'en': 'Upload File' },
    '新建文件夹': { 'zh-Hant': '新建資料夾', 'en': 'New Folder' },
    '删除当前文件夹': { 'zh-Hant': '刪除目前資料夾', 'en': 'Delete Current Folder' },
    '订阅': { 'zh-Hant': '訂閱', 'en': 'Subscription' },
    '点击使用时请打开应用内订阅地址设置对话框': { 'zh-Hant': '點擊使用時請開啟應用內訂閱位址設定對話框', 'en': 'Open the subscription URL settings dialog in the app when using it' },
    '本机地址': { 'zh-Hant': '本機位址', 'en': 'Local Address' },
    '使用': { 'zh-Hant': '使用', 'en': 'Use' },
    '局域网地址': { 'zh-Hant': '區域網路位址', 'en': 'LAN Address' },
    '关闭': { 'zh-Hant': '關閉', 'en': 'Close' },
    '删除文件': { 'zh-Hant': '刪除檔案', 'en': 'Delete File' },
    '确认上传?': { 'zh-Hant': '確認上傳?', 'en': 'Confirm upload?' },
    '取消': { 'zh-Hant': '取消', 'en': 'Cancel' },
    '请输入文件夹名称...': { 'zh-Hant': '請輸入資料夾名稱...', 'en': 'Enter folder name...' },
    '删除文件夹': { 'zh-Hant': '刪除資料夾', 'en': 'Delete Folder' },
    '加载中': { 'zh-Hant': '載入中', 'en': 'Loading' },
    '请输入搜索关键字': { 'zh-Hant': '請輸入搜尋關鍵字', 'en': 'Please enter a search keyword' },
    '请输入订阅地址': { 'zh-Hant': '請輸入訂閱位址', 'en': 'Please enter a subscription URL' },
    '请输入直播源地址': { 'zh-Hant': '請輸入直播源位址', 'en': 'Please enter a live source URL' },
    '请输入EPG地址': { 'zh-Hant': '請輸入 EPG 位址', 'en': 'Please enter an EPG URL' },
    '请至少输入一项配置内容': { 'zh-Hant': '請至少輸入一項設定內容', 'en': 'Please enter at least one configuration item' },
    '已提交全部配置并重载': { 'zh-Hant': '已提交全部設定並重載', 'en': 'All settings submitted and reloaded' },
    '提交失败，请检查网络': { 'zh-Hant': '提交失敗，請檢查網路', 'en': 'Submit failed. Please check your network' },
    '请输入需要推送的地址': { 'zh-Hant': '請輸入需要推送的位址', 'en': 'Please enter a URL to push' },
    '已推送': { 'zh-Hant': '已推送', 'en': 'Pushed' },
    '推送失败，请检查网络': { 'zh-Hant': '推送失敗，請檢查網路', 'en': 'Push failed. Please check your network' },
    '读取本地文件失败，可能没有存储权限': { 'zh-Hant': '讀取本機檔案失敗，可能沒有儲存權限', 'en': 'Failed to read local files; storage permission may be missing' },
    '是否删除 ': { 'zh-Hant': '是否刪除 ', 'en': 'Delete ' },
    '接收端已关闭投屏/推送接收': { 'zh-Hant': '接收端已關閉投屏/推送接收', 'en': 'Receiver has disabled cast/push receiving' },
    '推送地址不能为空': { 'zh-Hant': '推送位址不能為空', 'en': 'Push URL cannot be empty' },
    '已推送，直链地址将直接播放': { 'zh-Hant': '已推送，直連位址將直接播放', 'en': 'Pushed; direct link will play immediately' },
    '已推送给 push_agent 源解析': { 'zh-Hant': '已推送給 push_agent 來源解析', 'en': 'Pushed to push_agent source for parsing' },
    '检测到当前站点中未配置含 push_agent 的源，无法推送该地址': { 'zh-Hant': '偵測到目前站點未設定含 push_agent 的來源，無法推送此位址', 'en': 'No source with push_agent configured; cannot push this address' }
};

var currentLang = detectLang();
var _i18nTextNodes = [];
var _i18nAttrs = [];
var _i18nCollected = false;

function detectLang() {
    try {
        var saved = localStorage.getItem(I18N_LANG_KEY);
        if (saved === 'zh-Hans' || saved === 'zh-Hant' || saved === 'en') return saved;
    } catch (e) {}
    var lang = (navigator.language || navigator.userLanguage || 'zh-CN').toLowerCase();
    if (lang.indexOf('zh') === 0) {
        if (lang.indexOf('hant') >= 0 || lang.indexOf('tw') >= 0 || lang.indexOf('hk') >= 0 || lang.indexOf('mo') >= 0) {
            return 'zh-Hant';
        }
        return 'zh-Hans';
    }
    return 'en';
}

function tr(text) {
    if (!text) return text;
    if (currentLang === 'zh-Hans') return text;
    var entry = I18N_DICT[text];
    return entry && entry[currentLang] ? entry[currentLang] : text;
}

function collectI18nNodes() {
    if (_i18nCollected) return;
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, {
        acceptNode: function (node) {
            if (!node.nodeValue || !node.nodeValue.trim()) return NodeFilter.FILTER_REJECT;
            var p = node.parentElement;
            if (p && (p.tagName === 'SCRIPT' || p.tagName === 'STYLE')) return NodeFilter.FILTER_REJECT;
            return NodeFilter.FILTER_ACCEPT;
        }
    });
    var node;
    while ((node = walker.nextNode())) {
        var raw = node.nodeValue;
        var key = raw.trim();
        if (!I18N_DICT[key]) continue;
        var idx = raw.indexOf(key);
        _i18nTextNodes.push({
            node: node,
            key: key,
            leading: raw.substring(0, idx),
            trailing: raw.substring(idx + key.length)
        });
    }
    var attrs = ['placeholder', 'title', 'aria-label'];
    var elements = document.body.querySelectorAll('*');
    for (var i = 0; i < elements.length; i++) {
        for (var j = 0; j < attrs.length; j++) {
            var attr = attrs[j];
            var value = elements[i].getAttribute(attr);
            if (value && I18N_DICT[value.trim()]) {
                _i18nAttrs.push({ el: elements[i], attr: attr, key: value.trim() });
            }
        }
    }
    _i18nCollected = true;
}

function applyI18n() {
    collectI18nNodes();
    document.documentElement.lang = currentLang === 'zh-Hans' ? 'zh-CN' : (currentLang === 'zh-Hant' ? 'zh-TW' : 'en');
    _i18nTextNodes.forEach(function (item) {
        item.node.nodeValue = item.leading + tr(item.key) + item.trailing;
    });
    _i18nAttrs.forEach(function (item) {
        item.el.setAttribute(item.attr, tr(item.key));
    });
}

function initI18n() {
    applyI18n();
    var $sel = $('<select id="langSwitch" aria-label="Language"></select>');
    [['zh-Hans', '简体中文'], ['zh-Hant', '繁體中文'], ['en', 'English']].forEach(function (item) {
        $sel.append($('<option></option>').val(item[0]).text(item[1]));
    });
    $sel.val(currentLang).addClass('lang-switch').on('change', function () {
        currentLang = this.value;
        try {
            localStorage.setItem(I18N_LANG_KEY, currentLang);
        } catch (e) {}
        applyI18n();
    });
    $('body').append($sel);
}

function search() {
    var word = $('#search_key_word').val().trim();
    if (!word) {
        warnToast(tr('请输入搜索关键字'));
        return false;
    }
    doAction('search', { word: word });
}

function api() {
    var url = $('#diy_api_url').val().trim();
    if (!url) {
        warnToast(tr('请输入订阅地址'));
        return false;
    }
    doAction('api', { url: url });
}

function live() {
    var url = $('#diy_live_url').val().trim();
    if (!url) {
        warnToast(tr('请输入直播源地址'));
        return false;
    }
    doAction('live', { url: url });
}

function epg() {
    var url = $('#diy_epg_url').val().trim();
    if (!url) {
        warnToast(tr('请输入EPG地址'));
        return false;
    }
    doAction('epg', { url: url });
}

function submitAll() {
    var apiVal = $('#diy_api_url').val().trim();
    var liveVal = $('#diy_live_url').val().trim();
    var epgVal = $('#diy_epg_url').val().trim();
    // 每个输入框可独立填写推送，仅全部为空时提示不提交
    if (!apiVal && !liveVal && !epgVal) {
        warnToast(tr('请至少输入一项配置内容'));
        return false;
    }
    doAction('submit_all', {
        api: apiVal,
        live: liveVal,
        epg: epgVal
    }, function () {
        successToast(tr('已提交全部配置并重载'));
    }, function () {
        warnToast(tr('提交失败，请检查网络'));
    });
}

function push() {
    var url = $('#push_url').val().trim();
    if (!url) {
        warnToast(tr('请输入需要推送的地址'));
        return false;
    }
    doAction('push', { url: url }, function (data) {
        try {
            var res = typeof data === 'string' ? JSON.parse(data) : data;
            showPushStatus(res);
        } catch (e) {
            successToast(tr('已推送'));
        }
    }, function () {
        warnToast(tr('推送失败，请检查网络'));
    });
}

function pushStatusMessage(res) {
    if (!res) return tr('已推送');
    if (res.status === 'error') {
        if (res.code === 'cast_disabled') return tr('接收端已关闭投屏/推送接收');
        if (res.code === 'url_empty') return tr('推送地址不能为空');
        return res.message || tr('推送失败，请检查网络');
    }
    if (res.pushType === 'direct') return tr('已推送，直链地址将直接播放');
    if (res.pushType === 'detail') return tr('已推送给 push_agent 源解析');
    if (res.pushType === 'unsupported') return tr('检测到当前站点中未配置含 push_agent 的源，无法推送该地址');
    return res.message || tr('已推送');
}

function showPushStatus(res) {
    var $status = $('#push_status');
    $status.stop(true, true);
    var isError = res && res.status === 'error';
    var pushType = isError ? 'unsupported' : (['direct', 'detail', 'unsupported'].indexOf(res.pushType) >= 0 ? res.pushType : 'detail');
    var icon = isError || pushType === 'unsupported' ? '!' : '✓';
    var html = '<div class="push-status push-status--' + pushType + '">' +
        '<span class="push-status__icon">' + icon + '</span>' +
        '<span class="push-status__text">' + pushStatusMessage(res) + '</span>' +
        '</div>';
    $status.html(html).show();
    setTimeout(function () {
        $status.fadeOut();
    }, 3000);
}

function doAction(action, kv, onSuccess, onError) {
    kv['do'] = action;
    $.post('/action', kv, function (data) {
        if (typeof onSuccess === 'function') {
            onSuccess(data);
        }
    }).fail(function () {
        if (typeof onError === 'function') {
            onError();
        }
    });
    return false;
}

function successToast(msg) {
    $('#successToastContent').html(msg);
    $('#successToast').show();
    setTimeout(() => {
        $('#successToast').hide();
    }, 1500);
}

function tpl_top(path) {
    return `<a class="weui-cell  weui-cell_access" href="javascript:void(0)" onclick="listFile('` + path + `')">
    <div class="weui-cell__hd"><img src="`+ ic_dir + `" alt="" style="width: 32px; margin-right: 16px; display: block;"></div>
    <span class="weui-cell__bd">
        <span>..</span>
    </span>
    <span class="weui-cell__ft">
    </span>
    </a>`;
}

function tpl_dir(name, time, path) {
    return `<a class="weui-cell  weui-cell_access" href="#" onclick="listFile('` + path + `')">
    <div class="weui-cell__hd"><img src="`+ ic_dir + `" alt="" style="width: 32px; margin-right: 16px; display: block;"></div>
    <span class="weui-cell__bd">
    <span>`+ name + `</span>
        <div class="weui-cell__desc">`+ time + `</div>
    </span>
    <span class="weui-cell__ft">
    </span>
    </a>`;
}

function tpl_file(name, time, path, canDel) {
    return `<a class="weui-cell  weui-cell_access" href="javascript:void(0)" onclick="selectFile('` + path + `', ` + canDel + `)">
    <div class="weui-cell__hd"><img src="`+ ic_file + `" alt="" style="width: 32px; margin-right: 16px; display: block;"></div>
    <span class="weui-cell__bd">
        <span>`+ name + `</span>
        <div class="weui-cell__desc">`+ time + `</div>
    </span>
    </a>`;
}

function clear_list() {
    $('#file_list').html('');
}

function add_file(node) {
    $('#file_list').append(node);
}

let ic_dir = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAYAAABzenr0AAAABHNCSVQICAgIfAhkiAAAAAlwSFlzAAAA7AAAAOwBeShxvQAAABl0RVh0U29mdHdhcmUAd3d3Lmlua3NjYXBlLm9yZ5vuPBoAAAIoSURBVFiF7Ze/T9RgGMc/T9/WO+74IXdRNKCJxETPQaOJi8LoxiouTurmv+DAYvwH3JzVhOhgSHByMTqY6GBCCBFMcJFwURC4O1rbvo8DoIg9rvHuYOGTdGjfb/J88vZpn1Z0bKw7JjsiaCcJqMiCKQ1OyuhonLTeLG5MZlLQq/UCooqd/nwfuNcOAUfgSorcbR0fN20RACRF7hgzc0PtEJB47IGmCSq8EXjbOKjG+VG54Buv531puK/WkfO2L0cY+ZI5ksVfD84vTt91U5vCEBvH7qxU0GqV18PX+Xg2+e6GFmZXhPlc3zOX5dW0Do2xMbIeEBuXmVMX68Y8BwxQzhXFlWqtdQKbzA+cIch0pMq630vgX55DTJgY+Bn18ql8hyAqphb4VjjeMLPVeG722nOKztddw0EPTARPUws0ohqB3TRw8w2KAwyaCRara/i2u+niCqxHf85TPQWe+Jw2L3kX3GhaYCdip5xU74FV28dSPNB8QZR8VEbCiCe1h+kFWopCVLH42oWz58Xh98s/y9o+CWzjQOBA4EBg3wX+mgWxdwlrTtSJRrjBK0T99glUC49R52jdcG75Fp7/on0C4BGGIeWFMtsHRL4zT2/hMCoerebfHkgYTWm+2/+XHTsQ4h3y6D/ZnxgWjRKvt0wgv3QTa+rN/I0mbDVipxxLe3c5kWjNgqIOSOO/nRajMVu99kF0hi4iM4LQtSfVrWbigHMa21k35NEvWSq4Cnb1Ay8AAAAASUVORK5CYII=';
let ic_file = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAYAAABzenr0AAAABHNCSVQICAgIfAhkiAAAAAlwSFlzAAAA7AAAAOwBeShxvQAAABl0RVh0U29mdHdhcmUAd3d3Lmlua3NjYXBlLm9yZ5vuPBoAAAJdSURBVFiF7ZfLaxNRFMa/c+8MbZO0xAgmGIIxUmtsQCkobsSNO12I7v0PXAjuBDeCCN0I/gvdu3HhQlHBBwouTA1UUoulKXmYSDp59TEzx4XUpmFm0tsMTRd+u5l7uN9vvnvunRmCh+r1+km2+CWAlFedm5byP79PIHRx8tKk4VYjvCawTfvafs0BoN1qThWNYn7h3cK4EgDPI23P07Ox5pM7+zXfVqPRPFbulPO517nQngBmv3JwkwIPQXQDXDs9KAAANI1WtLpVXcx9yEU8AWY/WU95nRvL1tVbfhgLKXcgGq1oZe3XajabPdJdo3VfMOg2AAL7YQ8kUyewIiQs0wQAbG5sjHbqnUUARx0BAMi/IP4oEAxganpnFcuFEggU7q7x3AUHoaED9C6Bp5gZlmUpGQgSENL9OR0B2KUJCssFFAslJQAShPMXzkHX9b0DuCmRTCCRTCgB9JPzSeirhbeUEjDqBgyjoWQgiBCLxyCEcx8494DLZLZtwzbVmpAFeUaqlEA4EkY4Eu5fqKBDeg64bsNVVEoVJQMCITOTga47WznfJefJ4onjiMWjygBSk67jSgcRCYImlNqmr4beA0M/iP4ncDgT+BfBAUThmQDbpv+OPZ+8ngBa+xWEWfbFt9PqgJmh6/r7XR5OxduIkpcw9uMsWE4MZM7QMKoFq2uBF2dS6VO1vgArWzPIjDwHSUCOA2DXf0sFit9z6XS61nu7F8AEgLfrD/CtfQUhWR3YNzZS+ngzdPc+ps03TuO7Xjuzn61HzHQPDL1pAvaAu4AZJYvo+uPL9MWt5g/5NsVsHsMO8wAAAABJRU5ErkJggg==';

let current_root = '';
let current_parent = '';
let current_remote = '';
let current_file = '';

function selectFile(path, canDel) {
    current_file = path;
    if (canDel)
        $("#delFileBtn").show();
    else
        $("#delFileBtn").hide();
    $("#fileUrl1")[0].value = "clan://localhost/" + current_file;
    $("#fileUrl2")[0].value = current_remote + current_file;
    $("#fileInfoDialog").show();
}

function fileToApi(type) {
    if (type === 1) {
        doAction('api', { url: "clan://localhost/" + current_file });
    } else {
        doAction('api', { url: current_remote + current_file });
    }
}

function hideFileInfo() {
    $("#fileInfoDialog").hide();
}

function listFile(path) {
    $('#loadingToast').show();
    $.get('/file/' + path, function (res) {
        let info = JSON.parse(res);
        let parent = info.parent;
        let canDel = info.del === 1;
        current_root = path;
        current_parent = parent;
        current_remote = info.remote;
        let array = info.files;
        if (path === '' && array.length == 0)
            warnToast(tr('读取本地文件失败，可能没有存储权限'));
        clear_list();
        if (parent !== '.')
            add_file(tpl_top(parent));

        if (canDel) {
            $('#delCurFolder').show();
        } else {
            $('#delCurFolder').hide();
        }

        array.forEach(node => {
            if (node.dir === 1) {
                add_file(tpl_dir(node.name, node.time, node.path));
            } else {
                add_file(tpl_file(node.name, node.time, node.path, canDel));
            }
        });
        $('#loadingToast').hide();
    }).fail(function () {
        warnToast(tr('读取本地文件失败，可能没有存储权限'));
        $('#loadingToast').hide();
    });
}

function warnToast(msg) {
    $('#warnToastContent').html(msg);
    $('#warnToast').show();
    setTimeout(() => {
        $('#warnToast').hide();
    }, 1000);
}

function uploadFile() {
    $('#file_uploader').val("");
    $('#file_uploader').click();
}

function uploadTip() {
    let files = $('#file_uploader')[0].files;
    if (files.length <= 0)
        return false;
    let tip = '';
    for (var i = 0; i < files.length; i++) {
        tip += (files[i].name) + ',';
    }
    $('#uploadTipContent').html(tip);
    $('#uploadTip').show();
}

function doUpload(yes) {
    $('#uploadTip').hide();
    if (yes == 1) {
        let files = $('#file_uploader')[0].files;
        if (files.length <= 0)
            return false;
        var formData = new FormData();
        formData.append('path', current_root);
        for (i = 0; i < files.length; i++) {
            formData.append("files-" + i, files[i]);
        }
        $('#loadingToast').show();
        $.ajax({
            url: '/upload',
            type: 'post',
            data: formData,
            processData: false,
            contentType: false,
            complete: function () {
                $('#loadingToast').hide();
                listFile(current_root);
            }
        });
    }
}

function newFolder() {
    $('#newFolder').show();
}

function doNewFolder(yes) {
    $('#newFolder').hide();
    if (yes == 1) {
        let name = $('#newFolderContent')[0].value.trim();
        if (name.length <= 0)
            return false;
        $('#loadingToast').show();
        $.post('/newFolder', { path: current_root, name: '' + name }, function (data) {
            $('#loadingToast').hide();
            listFile(current_root);
        });
    }
}


function delFolder() {
    $('#delFolderContent').html(tr('是否删除 ') + current_root);
    $('#delFolder').show();
}

function doDelFolder(yes) {
    $('#delFolder').hide();
    if (yes == 1) {
        $('#loadingToast').show();
        $.post('/delFolder', { path: current_root }, function (data) {
            $('#loadingToast').hide();
            listFile(current_parent);
        });
    }
}

function delFile() {
    hideFileInfo();
    $('#delFileContent').html(tr('是否删除 ') + current_file);
    $('#delFile').show();
}

function doDelFile(yes) {
    $('#delFile').hide();
    if (yes == 1) {
        $('#loadingToast').show();
        $.post('/delFile', { path: current_file }, function (data) {
            $('#loadingToast').hide();
            listFile(current_root);
        });
    }
}

function showPanel(id) {
    let tab = $('#tab' + id)[0];
    $(tab).attr('aria-selected', 'true').addClass('weui-bar__item_on');
    $(tab).siblings('.weui-bar__item_on').removeClass('weui-bar__item_on').attr('aria-selected', 'false');
    var panelId = '#' + $(tab).attr('aria-controls');
    if (id === 3 && current_remote.length === 0) {
        listFile('')
    }
    $(panelId).css('display', 'block');
    $(panelId).siblings('.weui-tab__panel').css('display', 'none');
}

$(function () {
    initI18n();
    $('.weui-tabbar__item').on('click', function () {
        showPanel(parseInt($(this).attr('id').substr(3)));
    });
});

var url = window.location.href;
if (url.indexOf('push.html') > 0)
    showPanel(2);
else if (url.indexOf('api.html') > 0)
    showPanel(3);
else if (url.indexOf('all.html') > 0)
    showPanel(3);
else
    showPanel(1);