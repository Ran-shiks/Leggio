package app.leggio.ui.reader

/**
 * Workarounds for the system WebView, injected at document start (main frame) and prepended to the pdf.js worker
 * script (workers do not get document-start scripts):
 *
 * 1. Chrome below 128 (for example the Android 15 emulator image) lacks `URL.parse` and `Promise.try`, which pdf.js 6 calls.
 * 2. For responses made by `shouldInterceptRequest` the WebView adds `Content-Length: 0` before ours, so scripts read
 *    "0, 8318". pdf.js then thinks the file is empty, gives up range requests and downloads the whole file. The shim
 *    keeps the last value of a comma-separated `Content-Length`.
 */
const val COMPAT_SHIM =
    "if(!URL.parse){URL.parse=function(u,b){try{return new URL(u,b)}catch(e){return null}}};" +
        "if(!Promise.try){Promise.try=function(f){var a=Array.prototype.slice.call(arguments,1);" +
        "return new Promise(function(r){r(f.apply(undefined,a))})}};" +
        "[Map,WeakMap].forEach(function(M){var q=M.prototype;if(!q.getOrInsert){" +
        "q.getOrInsert=function(k,d){if(this.has(k))return this.get(k);this.set(k,d);return d};" +
        "q.getOrInsertComputed=function(k,f){if(this.has(k))return this.get(k);var v=f(k);this.set(k,v);return v}}});" +
        "if(!Uint8Array.prototype.toHex){Uint8Array.prototype.toHex=function(){var s='';" +
        "for(var i=0;i<this.length;i++)s+=(this[i]<16?'0':'')+this[i].toString(16);return s};" +
        "Uint8Array.fromHex=function(h){var a=new Uint8Array(h.length>>1);" +
        "for(var i=0;i<a.length;i++)a[i]=parseInt(h.substr(i*2,2),16);return a};" +
        "Uint8Array.prototype.toBase64=function(){var s='';for(var i=0;i<this.length;i++)s+=String.fromCharCode(this[i]);" +
        "return btoa(s)};" +
        "Uint8Array.fromBase64=function(b){var s=atob(b),a=new Uint8Array(s.length);" +
        "for(var i=0;i<s.length;i++)a[i]=s.charCodeAt(i);return a}}" +
        "(function(){function fix(n,v){if(v&&String(n).toLowerCase()==='content-length'){var p=String(v).split(/,\\s*/);" +
        "return p[p.length-1]}return v}" +
        "if(self.XMLHttpRequest){var x=XMLHttpRequest.prototype.getResponseHeader;" +
        "XMLHttpRequest.prototype.getResponseHeader=function(n){return fix(n,x.call(this,n))}}" +
        "if(self.Headers){var g=Headers.prototype.get;Headers.prototype.get=function(n){return fix(n,g.call(this,n))}}})();\n"
