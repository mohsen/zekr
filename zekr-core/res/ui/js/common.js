/*
 *               In the name of Allah
 * This file is part of The Zekr Project. Use is subject to
 * license terms.
 *
 * @author Mohsen Saboorian
 */

String.prototype.trim = function() {
    return this.replace(/([\s\xA0]+$)|(^[\s\xA0]+)/g, '');
};

var ayaFocusHooks = [];

// Browser <-> SWT communication
function gotoSuraAya(sura, aya, page) { // use it when sura changed
    if (aya == null && typeof sura === 'string' && sura.indexOf('-') >= 0) {
        var location = sura.split('-');
        sura = location[0]; aya = location[1];
    }
    if (typeof javaFunction === 'function') {
        javaFunction('ZEKR::GOTO', sura, aya, page);
    }
}
function redirect(sura, aya) { // used for search results
    if (typeof javaFunction === 'function') {
        javaFunction('ZEKR::REDIRECT', sura, aya);
    }
}
function translate(sura, aya) {
    if (aya == null && typeof sura === 'string' && sura.indexOf('-') >= 0) {
        var location = sura.split('-');
        sura = location[0]; aya = location[1];
    }
    if (typeof javaFunction === 'function') {
        javaFunction('ZEKR::TRANS', sura, aya);
    }
}
function play(loc, isPlay) {
    if (typeof javaFunction === 'function') {
        javaFunction('ZEKR::PLAY', loc, isPlay);
    }
}

function zoom(z, trans) {
    if (typeof javaFunction === 'function') {
        javaFunction('ZEKR::ZOOM', z, trans);
    }
}

function error(e) {
	alert("An unexpected error occurred:\n" + "[" + e.name + ":" + e.number + "] " + e.message + "\n");
}
