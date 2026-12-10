var oldAyaId = null;

document.addEventListener('keyup', function(event) {
    if (event.key === 'Backspace' && !/^(INPUT|TEXTAREA)$/.test(event.target.nodeName) &&
            !event.target.isContentEditable) {
        history.go(-1);
    }
});

function scrollToElement(element, offset) {
    if (element) {
        window.scrollTo({top: Math.max(0, element.getBoundingClientRect().top + window.pageYOffset - offset), behavior: 'smooth'});
    }
}

function refocus() {
    var sura = document.getElementById('hiddenSuraNum');
    var aya = document.getElementById('hiddenAyaNum');
    if (!sura || !aya) return;
    var element = document.getElementById(sura.value + '_' + aya.value);
    scrollToElement(element, aya.value != 1 && element && getBrowserHeight() > getObjectHeight(element) ? getBrowserHeight() / 5 : 200);
}

function navtoSuraAya() {
    var sura = document.getElementById('suraNav').value.trim();
    var aya = document.getElementById('ayaNav').value.trim();
    var pageInput = document.getElementById('pageNav');
    var page = pageInput ? pageInput.value.trim() : '';
    if (/^\d+$/.test(sura) && /^\d+$/.test(aya)) gotoSuraAya(sura, aya, page);
}

function bindNavigationInputs() {
    document.querySelectorAll('#suraNav, #ayaNav, #pageNav').forEach(function(input) {
        input.addEventListener('keyup', function(event) {
            if (event.key === 'Enter') navtoSuraAya();
        });
    });
}

function getObjectHeight(obj) { return obj.offsetHeight; }
// Views are rendered without a doctype (quirks mode), where documentElement.clientHeight is the whole
// document's height rather than the viewport's, so prefer innerHeight.
function getBrowserHeight() { return window.innerHeight || document.documentElement.clientHeight || document.body.clientHeight; }
// Space taken by the fixed header bar, so a focused item is not scrolled underneath it.
function getHeaderOffset() {
    var header = document.getElementById('headerBar');
    return header ? Math.max(45, Math.ceil(header.getBoundingClientRect().bottom) + 6) : 45;
}

function highlightAya(id) {
    var sign = document.getElementById('sign_' + id);
    var aya = document.getElementById(id);
    if (sign) sign.classList.add('selectedAyaSign');
    if (aya) aya.classList.add('selectedAya');
}

function unHighlightAya(id) {
    var sign = document.getElementById('sign_' + id);
    var aya = document.getElementById(id);
    if (sign) sign.classList.remove('selectedAyaSign');
    if (aya) aya.classList.remove('selectedAya');
}

function focusOnAya(suraNum, ayaNum) {
    var ayaId = suraNum + '_' + ayaNum;
    var aya = document.getElementById(ayaId);
    if (!aya) return;
    [['suraNav', suraNum], ['ayaNav', ayaNum], ['hiddenSuraNum', suraNum], ['hiddenAyaNum', ayaNum]].forEach(function(pair) {
        var input = document.getElementById(pair[0]);
        if (input) input.value = pair[1];
    });
    if (oldAyaId !== null) unHighlightAya(oldAyaId);
    highlightAya(ayaId);
    var oh = getObjectHeight(aya), bh = getBrowserHeight();
    var top = getHeaderOffset();
    scrollToElement(aya, ayaNum != 1 ? (bh > oh + bh / 5 ? Math.max(bh / 5, top) : top) : 200);
    oldAyaId = ayaId;
    var args = arguments;
    ayaFocusHooks.forEach(function(hook) { hook.call(hook, args); });
}
