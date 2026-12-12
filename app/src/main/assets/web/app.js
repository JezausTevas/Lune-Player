/*
 * Lune Player remote — the web UI served by the TV.
 * Interface and behaviour modelled on Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later.
 * Plain JS, no build step: the TV serves this file as-is.
 */
'use strict';

/* ================================================================ icons (Material, Apache-2.0) */

const ICONS = {
  home: 'M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z',
  search: 'M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z',
  grid: 'M4 11h5V5H4v6zm0 7h5v-6H4v6zm6 0h5v-6h-5v6zm6 0h5v-6h-5v6zm-6-7h5V5h-5v6zm6-6v6h5V5h-5z',
  note: 'M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z',
  play: 'M8 5.14v13.72c0 .79.87 1.27 1.54.84l10.8-6.86c.62-.39.62-1.29 0-1.69L9.54 4.3C8.87 3.87 8 4.35 8 5.14z',
  pause: 'M8 19c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2v10c0 1.1.9 2 2 2zm6-12v10c0 1.1.9 2 2 2s2-.9 2-2V7c0-1.1-.9-2-2-2s-2 .9-2 2z',
  next: 'M7.58 16.89l5.77-4.07c.56-.4.56-1.24 0-1.63L7.58 7.11C6.91 6.65 6 7.12 6 7.93v8.14c0 .81.91 1.28 1.58.82zM16 7v10c0 .55.45 1 1 1s1-.45 1-1V7c0-.55-.45-1-1-1s-1 .45-1 1z',
  prev: 'M7 6c.55 0 1 .45 1 1v10c0 .55-.45 1-1 1s-1-.45-1-1V7c0-.55.45-1 1-1zm3.66 6.82l5.77 4.07c.66.47 1.58-.01 1.58-.82V7.93c0-.81-.91-1.28-1.58-.82l-5.77 4.07c-.57.4-.57 1.24 0 1.64z',
  shuffle: 'M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z',
  repeat: 'M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z',
  repeatOne: 'M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z',
  queue: 'M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18c-.31-.11-.65-.18-1-.18-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3V8h3V6h-5z',
  volume: 'M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z',
  volumeOff: 'M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51A8.8 8.8 0 0 0 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06a8.99 8.99 0 0 0 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z',
  more: 'M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z',
  close: 'M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z',
  infinity: 'M18.6 6.62c-1.44 0-2.8.56-3.77 1.53L12 10.66 10.48 12h.01L7.8 14.39c-.64.64-1.49.99-2.4.99-1.87 0-3.39-1.51-3.39-3.38S3.53 8.62 5.4 8.62c.91 0 1.76.35 2.44 1.03l1.13 1 1.51-1.34L9.22 8.2A5.37 5.37 0 0 0 5.4 6.62C2.42 6.62 0 9.04 0 12s2.42 5.38 5.4 5.38c1.44 0 2.8-.56 3.77-1.53l2.83-2.5.01.01L13.52 12h-.01l2.69-2.39c.64-.64 1.49-.99 2.4-.99 1.87 0 3.39 1.51 3.39 3.38s-1.52 3.38-3.39 3.38c-.9 0-1.76-.35-2.44-1.03l-1.14-1.01-1.51 1.34 1.27 1.12a5.39 5.39 0 0 0 3.82 1.57c2.98 0 5.4-2.41 5.4-5.38s-2.42-5.37-5.4-5.37z',
  radio: 'M12 6c-3.31 0-6 2.69-6 6s2.69 6 6 6 6-2.69 6-6-2.69-6-6-6zm0 10c-2.21 0-4-1.79-4-4s1.79-4 4-4 4 1.79 4 4-1.79 4-4 4zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zM12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8z',
  addQueue: 'M14 10H3v2h11v-2zm0-4H3v2h11V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM3 16h7v-2H3v2z',
  thumbUp: 'M1 21h4V9H1v12zm22-11c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.59 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2z',
  thumbUpOff: 'M9 21h9c.83 0 1.54-.5 1.84-1.22l3.02-7.05c.09-.23.14-.47.14-.73v-2c0-1.1-.9-2-2-2h-6.31l.95-4.57.03-.32c0-.41-.17-.79-.44-1.06L14.17 1 7.58 7.59C7.22 7.95 7 8.45 7 9v10c0 1.1.9 2 2 2zM9 9l4.34-4.34L12 10h9v2l-3 7H9V9zM1 9h4v12H1z',
  thumbDown: 'M15 3H6c-.83 0-1.54.5-1.84 1.22l-3.02 7.05c-.09.23-.14.47-.14.73v2c0 1.1.9 2 2 2h6.31l-.95 4.57-.03.32c0 .41.17.79.44 1.06L9.83 23l6.59-6.59c.36-.36.58-.86.58-1.41V5c0-1.1-.9-2-2-2zm4 0v12h4V3h-4z',
  thumbDownOff: 'M15 3H6c-.83 0-1.54.5-1.84 1.22l-3.02 7.05c-.09.23-.14.47-.14.73v2c0 1.1.9 2 2 2h6.31l-.95 4.57-.03.32c0 .41.17.79.44 1.06L9.83 23l6.59-6.59c.36-.36.58-.86.58-1.41V5c0-1.1-.9-2-2-2zm0 12l-4.34 4.34L12 14H3v-2l3-7h9v10zm4-12h4v12h-4z',
  playlistAdd: 'M14 10H2v2h12v-2zm0-4H2v2h12V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM2 16h8v-2H2v2z',
  playlistRemove: 'M14 10H3v2h11v-2zm0-4H3v2h11V6zM3 16h7v-2H3v2zm11.41 6L17 19.41 19.59 22 21 20.59 18.41 18 21 15.41 19.59 14 17 16.59 14.41 14 13 15.41 15.59 18 13 20.59 14.41 22z',
  trash: 'M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z',
  plus: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  checkOn: 'M19 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.11 0 2-.9 2-2V5c0-1.1-.89-2-2-2zm-9 14l-5-5 1.41-1.41L10 14.17l7.59-7.59L19 8l-9 9z',
  checkOff: 'M19 5v14H5V5h14m0-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2z',
  playNext: 'M3 10h11v2H3zm0-4h11v2H3zm0 8h7v2H3zm13-1v8l6-4z',
  album: 'M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z',
  artist: 'M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z',
  down: 'M16.59 8.59L12 13.17 7.41 8.59 6 10l6 6 6-6z',
  up: 'M7.41 15.41L12 10.83l4.59 4.58L18 14l-6-6-6 6z',
  left: 'M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z',
  right: 'M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z',
  clear: 'M5 13h14v-2H5v2zm-2 4h14v-2H3v2zM7 7v2h14V7H7z',
  history: 'M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42A8.95 8.95 0 0 0 13 21a9 9 0 0 0 0-18zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z',
  library: 'M4 6H2v14c0 1.1.9 2 2 2h14v-2H4V6zm16-4H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-1 9h-4v4h-2v-4H9V9h4V5h2v4h4v2z',
  logout: 'M17 7l-1.41 1.41L18.17 11H8v2h10.17l-2.58 2.58L17 17l5-5zM4 5h8V3H4c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h8v-2H4V5z',
  copy: 'M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z',
  open: 'M19 19H5V5h7V3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14c1.1 0 2-.9 2-2v-7h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z',
  lyrics: 'M3 18h12v-2H3v2zM3 6v2h18V6H3zm0 7h18v-2H3v2z',
  tune: 'M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z',
  cast: 'M21 3H3c-1.1 0-2 .9-2 2v3h2V5h18v14h-7v2h7c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM1 18v3h3c0-1.66-1.34-3-3-3zm0-4v2c2.76 0 5 2.24 5 5h2c0-3.87-3.13-7-7-7zm0-4v2c4.97 0 9 4.03 9 9h2c0-6.08-4.93-11-11-11z',
  settings: 'M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54a.48.48 0 0 0-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.49.49 0 0 0-.59.22L2.74 8.87a.48.48 0 0 0 .12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6A3.6 3.6 0 1 1 12 8.4a3.6 3.6 0 0 1 0 7.2z',
  notify: 'M12 22c1.1 0 2-.9 2-2h-4c0 1.1.89 2 2 2zm6-6v-5c0-3.07-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z',
  notifyOff: 'M20 18.69L7.84 6.14 5.27 3.49 4 4.76l2.8 2.8v.01c-.52.99-.8 2.16-.8 3.42v5l-2 2v1h13.73l2 2L21 19.72l-1-1.03zM12 22c1.11 0 2-.89 2-2h-4c0 1.11.89 2 2 2zm6-7.32V11c0-3.08-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68c-.15.03-.29.08-.42.12-.1.03-.2.07-.3.11h-.01c-.01 0-.01 0-.02.01-.23.09-.46.2-.68.31 0 0-.01 0-.01.01L18 14.68z',
  power: 'M13 3h-2v10h2V3zm4.83 2.17l-1.42 1.42A6.92 6.92 0 0 1 19 12c0 3.87-3.13 7-7 7A6.995 6.995 0 0 1 7.58 6.58L6.17 5.17A8.932 8.932 0 0 0 3 12a9 9 0 0 0 18 0c0-2.74-1.23-5.18-3.17-6.83z',
  tv: 'M21 3H3c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h5v2h8v-2h5c1.1 0 1.99-.9 1.99-2L23 5c0-1.1-.9-2-2-2zm0 14H3V5h18v12z',
  volumeDown: 'M18.5 12c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM5 9v6h4l5 5V4L9 9H5z',
  drag: 'M20 9H4v2h16V9zM4 15h16v-2H4v2z',
  qr: 'M3 11h8V3H3v8zm2-6h4v4H5V5zM3 21h8v-8H3v8zm2-6h4v4H5v-4zM13 3v8h8V3h-8zm6 6h-4V5h4v4zM13 13h2v2h-2zM15 15h2v2h-2zM13 17h2v2h-2zM17 17h2v2h-2zM19 19h2v2h-2zM15 19h2v2h-2zM17 13h2v2h-2zM19 15h2v2h-2z',
};

function icon(name, cls = '') {
  const ns = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('class', `icon ${cls}`.trim());
  svg.setAttribute('aria-hidden', 'true');
  const p = document.createElementNS(ns, 'path');
  p.setAttribute('d', ICONS[name] || '');
  svg.appendChild(p);
  return svg;
}

/* ================================================================ DOM helpers */

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];

/** Hyperscript: el('div.a.b', {onclick, title, style}, child, 'text', [more]). Never uses innerHTML. */
function el(spec, props, ...kids) {
  const [tag, ...classes] = spec.split('.');
  const node = document.createElement(tag || 'div');
  if (classes.length) node.className = classes.join(' ');
  if (props && (typeof props !== 'object' || props instanceof Node || Array.isArray(props))) {
    kids.unshift(props);
    props = null;
  }
  for (const [k, v] of Object.entries(props || {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) {
      node.addEventListener(k.slice(2), v);
      // Kept so the remote's long-press can open the same menu without a synthetic event.
      if (k === 'oncontextmenu') node._contextMenu = v;
    }
    else if (k === 'class') node.className += (node.className ? ' ' : '') + v;
    else if (k === 'style' && typeof v === 'object') {
      for (const [sk, sv] of Object.entries(v)) {
        if (sk.startsWith('--')) node.style.setProperty(sk, sv);
        else node.style[sk] = sv;
      }
    }
    else if (k === 'dataset') Object.assign(node.dataset, v);
    else if (k in node && k !== 'list' && k !== 'type') node[k] = v;
    else node.setAttribute(k, v === true ? '' : v);
  }
  append(node, kids);
  return node;
}

function append(node, kids) {
  for (const k of kids.flat(Infinity)) {
    if (k == null || k === false) continue;
    node.appendChild(k instanceof Node ? k : document.createTextNode(String(k)));
  }
  return node;
}

function img(src, size, cls = '', alt = '') {
  const i = el('img', { class: cls, alt, decoding: 'async', referrerPolicy: 'no-referrer' });
  if (!src) return i;
  // Through the TV first (it can always reach Google), then straight from Google, then give up.
  const direct = sized(src, size);
  const tries = [proxied(direct), direct];
  const next = () => {
    const u = tries.shift();
    if (u) i.src = u;
    else i.style.visibility = 'hidden';
  };
  i.addEventListener('error', next);
  next();
  return i;
}

/** Limusic's `thumb()`: ask Google's image server for the size we draw at. */
function sized(url, px) {
  if (!url) return '';
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  px = Math.round(px * dpr);
  // hqdefault exists for every video; maxresdefault (what Limusic asks for) often 404s.
  const video = /^https:\/\/i\.ytimg\.com\/vi\/([\w-]{11})\//.exec(url);
  if (video && px >= 360) return `https://i.ytimg.com/vi/${video[1]}/hqdefault.jpg`;
  if (/=w\d+-h\d+/.test(url)) return url.replace(/=w\d+-h\d+/, `=w${px}-h${px}`);
  if (/=s\d+/.test(url)) return url.replace(/=s\d+/, `=s${px}`);
  return url;
}

const proxied = (url) => '/img?u=' + encodeURIComponent(url);

/** Artwork URL for CSS backgrounds (served by the TV). */
const thumb = (url, px) => (url ? proxied(sized(url, px)) : '');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function fmt(ms) {
  if (!isFinite(ms) || ms < 0) ms = 0;
  const s = Math.floor(ms / 1000);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = String(s % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${sec}` : `${m}:${sec}`;
}

function debounce(fn, ms) {
  let t;
  return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); };
}

/* ================================================================ API */

const cache = new Map();

async function apiGet(path, { fresh = false } = {}) {
  const hit = cache.get(path);
  if (!fresh && hit && Date.now() - hit.at < 5 * 60_000) return hit.data;
  const r = await fetch('/api/' + path);
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(data.error || `HTTP ${r.status}`);
  cache.set(path, { at: Date.now(), data });
  return data;
}

async function apiPost(path, body = {}) {
  try {
    const r = await fetch('/api/' + path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify(body),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error(data.error || `HTTP ${r.status}`);
    if (data && data.version != null) applyState(data);
    return data;
  } catch (e) {
    toast(e.message || 'Something went wrong', true);
    throw e;
  }
}

const q = (o) => Object.entries(o).filter(([, v]) => v != null && v !== '').map(([k, v]) => `${k}=${encodeURIComponent(v)}`).join('&');

/* ================================================================ playback commands */

/** A card (BrowseItem) of kind "song" as a queue row (SongItem). */
function cardToSong(c) {
  return {
    videoId: c.id, title: c.title, artists: c.subtitle || '', artistRuns: c.artistRuns || [],
    artistId: (c.artistRuns || []).find((r) => r.id)?.id, albumId: c.albumId, duration: c.duration,
    thumbnail: c.thumbnail, isVideo: !!c.isVideo, explicit: !!c.explicit,
  };
}

/**
 * Picking the song that is already on (a card, a row, a queue entry) opens the full-screen player
 * instead of starting it over: on a remote, that's the quickest way there. Shuffle and radio
 * starts ask for something new, so they always go through.
 */
function openIfPlaying(videoId) {
  if (!videoId || videoId !== state?.current?.videoId) return false;
  closeMenu();
  // The queue panel would sit over the player (in landscape it goes beside it, and stays).
  if (queueOpen && !SIDE_BY_SIDE.matches) toggleQueue();
  openNowPlaying();
  return true;
}

/** This page runs on the device that serves it (the TV's own screen, or the app on a phone). */
const SERVED_HERE = ['127.0.0.1', 'localhost', '[::1]', '::1'].includes(location.hostname);

/** Shown in the Lune app (TV mode `?tv=1`, touch `?app=1`), not in an ordinary browser. */
const IN_APP = /[?&](tv|app)=/.test(location.search);

/** What the UI calls the device that plays the music: a TV, a set-top box, a phone, a tablet. */
const PLAYER = SERVED_HERE ? 'this device' : 'the player device';
const PLAYER_S = SERVED_HERE ? 'this device’s' : 'the player device’s';
const cap = (s) => s.charAt(0).toUpperCase() + s.slice(1);

/**
 * The sidebar's "Playing on …": the player's name (Settings → Name, else the device's own, like
 * "TVZone TX12"), as soon as its settings are known; until then, what it is to this page.
 */
function renderWhere(settings) {
  const name = (settings?.deviceName || settings?.deviceNameDefault || '').trim();
  $('#where').textContent = `Playing on ${name || PLAYER}`;
}

const cmd = {
  playSongs: (songs, index = 0, opts = {}) =>
    !opts.shuffle && !opts.radio && openIfPlaying(songs[index]?.videoId)
      ? Promise.resolve()
      : apiPost('queue/play', { songs, index, ...opts }),
  playSong: (song) => (openIfPlaying(song?.videoId) ? Promise.resolve() : apiPost('queue/song', { song })),
  add: (songs, next) => apiPost('queue/add', { songs, next }).then(() => toast(next ? 'Playing next' : 'Added to queue')),
  collection: (id, opts = {}) => {
    if (opts.add) toast('Adding…');
    return apiPost('queue/collection', { id, ...opts }).then(() => { if (opts.add) toast(opts.add === 'next' ? 'Playing next' : 'Added to queue'); });
  },
  radio: (playlistId, videoId) => apiPost('queue/radio', { playlistId, videoId }).then(() => toast('Starting radio')),
  songRadio: (song) => cmd.radio('RDAMVM' + song.videoId, song.videoId),
  toggle: () => apiPost('player/toggle'),
  play: () => apiPost('player/play'),
  pause: () => apiPost('player/pause'),
  next: () => apiPost('player/next'),
  prev: () => apiPost('player/prev'),
  /** Always the previous track, never a restart of this one (a swipe on the cover). */
  prevTrack: () => apiPost('player/prev', { track: true }),
  seek: (ms) => apiPost('player/seek', { ms: Math.round(ms) }),
  volume: (value) => apiPost('player/volume', { value }),
  shuffle: (on) => apiPost('player/shuffle', { on }),
  repeat: (mode) => apiPost('player/repeat', { mode }),
  autoplay: (on) => apiPost('player/autoplay', { on }),
  jump: (index) => {
    if (index === state?.index && openIfPlaying(state?.current?.videoId)) return Promise.resolve();
    return apiPost('queue/jump', { index });
  },
  remove: (index) => apiPost('queue/remove', { index }),
  move: (from, to) => apiPost('queue/move', { from, to }),
  clearUpcoming: () => apiPost('queue/clear-upcoming'),
};

/* ================================================================ menus & toasts */

function toast(msg, err = false) {
  const t = el('div.toast', { class: err ? 'err' : '' }, msg);
  $('#toasts').appendChild(t);
  setTimeout(() => t.remove(), err ? 4500 : 2200);
}

let menuOpenedAt = 0;
let focusBeforeMenu = null;
function openMenu(anchor, items, header) {
  const m = $('#menu');
  if (m.hidden) focusBeforeMenu = document.activeElement;
  m.replaceChildren();
  if (header) m.appendChild(el('div.mh.ellipsis', header));
  for (const it of items.filter(Boolean)) {
    m.appendChild(el('button.mi', {
      type: 'button',
      onclick: (e) => { e.stopPropagation(); closeMenu(); it.action(); },
    }, icon(it.icon, 'sm'), it.label));
  }
  m.hidden = false;
  const r = anchor.getBoundingClientRect ? anchor.getBoundingClientRect() : { left: anchor.x, top: anchor.y, bottom: anchor.y, right: anchor.x };
  const mw = m.offsetWidth, mh = m.offsetHeight;
  let x = Math.min(r.right - mw, window.innerWidth - mw - 8);
  x = Math.max(8, x);
  let y = r.bottom + 4;
  if (y + mh > window.innerHeight - 8) y = Math.max(8, r.top - mh - 4);
  m.style.left = x + 'px';
  m.style.top = y + 'px';
  menuOpenedAt = Date.now();
  m.querySelector('.mi')?.focus({ preventScroll: true });
}

function closeMenu() {
  const m = $('#menu');
  if (m.hidden) return;
  const hadFocus = m.contains(document.activeElement);
  m.hidden = true;
  // Remote control: give focus back to what the menu was opened from.
  if (hadFocus && focusBeforeMenu && document.body.contains(focusBeforeMenu)) focusBeforeMenu.focus({ preventScroll: true });
  focusBeforeMenu = null;
}
document.addEventListener('click', (e) => { if (Date.now() - menuOpenedAt > 50 && !$('#menu').contains(e.target)) closeMenu(); });
document.addEventListener('keydown', (e) => {
  if (e.key !== 'Escape') return;
  closeMenu();
  closeNowPlaying();
  if (signinOpen) closeSignIn(true);
  else if (!$('#modal').hidden) $('#modal').onclick?.();
});
window.addEventListener('resize', closeMenu);
$('#main').addEventListener('scroll', closeMenu, { passive: true });

function songMenu(song, extra = []) {
  const signedIn = account.status === 'signedIn';
  const r = ratingOf(song);
  return [
    ...extra,
    signedIn && (r === 'LIKE'
      ? { label: 'Remove like', icon: 'thumbUp', action: () => rateSong(song, 'INDIFFERENT') }
      : { label: 'Like', icon: 'thumbUpOff', action: () => rateSong(song, 'LIKE') }),
    signedIn && (r === 'DISLIKE'
      ? { label: 'Remove dislike', icon: 'thumbDown', action: () => rateSong(song, 'INDIFFERENT') }
      : { label: 'Dislike', icon: 'thumbDownOff', action: () => rateSong(song, 'DISLIKE') }),
    signedIn && { label: 'Add to playlist…', icon: 'playlistAdd', action: () => openPlaylistPicker(song) },
    { label: 'Play next', icon: 'playNext', action: () => cmd.add([song], true) },
    { label: 'Add to queue', icon: 'addQueue', action: () => cmd.add([song], false) },
    { label: 'Start radio', icon: 'radio', action: () => cmd.songRadio(song) },
    song.albumId && { label: 'Go to album', icon: 'album', action: () => go(`#/album/${song.albumId}`) },
    ...artistLinks(song).map((r) => ({ label: `Go to ${r.text}`, icon: 'artist', action: () => go(`#/artist/${r.id}`) })),
  ];
}

// --- the account's ratings and playlists ------------------------------------------------------

// Ratings known here: set from this page, the current song's from the state (`rating`), else
// what the row itself said (`likeStatus`, on playlist and library rows).
const ratingCache = new Map();

function ratingOf(song) {
  if (!song?.videoId) return null;
  if (ratingCache.has(song.videoId)) return ratingCache.get(song.videoId);
  if (state?.current?.videoId === song.videoId && state.rating) return state.rating;
  return song.likeStatus || null;
}

/** Like, dislike or clear ([rating]: LIKE, DISLIKE, INDIFFERENT): shown at once, undone if refused. */
async function rateSong(song, rating) {
  const before = ratingOf(song);
  ratingCache.set(song.videoId, rating);
  refreshRatingButtons();
  try {
    await apiPost('song/rate', { videoId: song.videoId, rating });
    toast(rating === 'LIKE' ? 'Added to Liked songs' : rating === 'DISLIKE' ? 'Disliked' : 'Rating removed');
  } catch {
    ratingCache.set(song.videoId, before);
    refreshRatingButtons();
  }
}

/** The bar's and the full screen's like buttons show the new rating. */
function refreshRatingButtons() {
  lastNowKey = '';
  npKey = '';
  if (state?.current) { renderBar(); if (npOpen) renderNowPlaying(); }
}

/** A like (and optionally dislike) toggle for [song]; nothing when signed out. */
function ratingButtons(song, { dislike = false } = {}) {
  if (account.status !== 'signedIn' || !song) return [];
  const r = ratingOf(song);
  return [
    el('button.icon-btn.rate', {
      type: 'button', class: r === 'LIKE' ? 'on' : '', 'aria-pressed': String(r === 'LIKE'),
      title: r === 'LIKE' ? 'Liked: remove like' : 'Like',
      onclick: (e) => { e.stopPropagation(); rateSong(song, r === 'LIKE' ? 'INDIFFERENT' : 'LIKE'); },
    }, icon(r === 'LIKE' ? 'thumbUp' : 'thumbUpOff')),
    dislike && el('button.icon-btn.rate', {
      type: 'button', class: r === 'DISLIKE' ? 'on' : '', 'aria-pressed': String(r === 'DISLIKE'),
      title: r === 'DISLIKE' ? 'Disliked: remove dislike' : 'Dislike',
      onclick: (e) => { e.stopPropagation(); rateSong(song, r === 'DISLIKE' ? 'INDIFFERENT' : 'DISLIKE'); },
    }, icon(r === 'DISLIKE' ? 'thumbDown' : 'thumbDownOff')),
  ];
}

/** A dialog in #modal: a close button, then [body]; focus on its first control. */
function openDialog(body, { onClose } = {}) {
  const m = $('#modal');
  const close = () => { m.hidden = true; m.onclick = null; onClose?.(); };
  m.classList.remove('wide');
  m.replaceChildren(el('div.dialog', { role: 'dialog', 'aria-modal': 'true', onclick: (e) => e.stopPropagation() },
    el('button.icon-btn.sm.x', { type: 'button', 'aria-label': 'Close', onclick: close }, icon('close', 'sm')),
    body));
  m.onclick = close;
  m.hidden = false;
  m.querySelector('.dialog button:not(.x), .dialog input')?.focus({ preventScroll: true });
  return close;
}

/**
 * "Add to playlist": the account's playlists (YouTube's own "Save to" list), each ticked when it
 * holds the song. Ticking adds, unticking removes; a new playlist can be made with the song in it.
 */
function openPlaylistPicker(song) {
  const list = el('div.pl-picker', loading());
  const name = el('input.text-input', { type: 'text', maxLength: 150, placeholder: 'New playlist name', 'aria-label': 'New playlist name' });
  const create = async () => {
    const title = name.value.trim();
    if (!title) { name.focus(); return; }
    try {
      await apiPost('playlist/create', { title, videoIds: [song.videoId] });
      cache.delete('library?kind=playlists');
      toast(`Created “${title}” with this song`);
      close();
    } catch { /* toasted */ }
  };
  name.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); create(); } });
  const close = openDialog([
    el('h2', 'Add to playlist'),
    el('p.muted.ellipsis', song.title + (song.artists ? ` · ${song.artists}` : '')),
    list,
    el('div.pl-new', name, el('button.btn.primary', { type: 'button', onclick: create }, icon('plus', 'sm'), 'Create')),
  ]);
  const render = (playlists) => {
    if (!playlists.length) { list.replaceChildren(el('p.muted', 'No playlists yet: name one below.')); return; }
    list.replaceChildren(...playlists.map((p) => {
      const b = el('button.pl-option', { type: 'button', 'aria-pressed': String(p.contains) },
        icon(p.contains ? 'checkOn' : 'checkOff', 'sm'), el('span.ellipsis', p.title));
      b.addEventListener('click', async () => {
        if (b.disabled) return;
        b.disabled = true;
        const adding = !p.contains;
        try {
          if (p.id === 'LM') {
            // Liked Music is the likes: a rating, not a playlist edit.
            await rateSong(song, adding ? 'LIKE' : 'INDIFFERENT');
            p.contains = ratingOf(song) === 'LIKE';
            cache.delete('library?kind=songs');
          } else {
            const r = await apiPost(adding ? 'playlist/add' : 'playlist/remove', { playlistId: p.id, videoId: song.videoId });
            p.contains = adding;
            toast(adding ? (r.added === false ? `Already in “${p.title}”` : `Added to “${p.title}”`) : `Removed from “${p.title}”`);
          }
          b.setAttribute('aria-pressed', String(p.contains));
          b.firstChild.replaceWith(icon(p.contains ? 'checkOn' : 'checkOff', 'sm'));
          cache.delete('playlist?' + q({ id: 'VL' + p.id }));
        } catch { /* toasted */ }
        b.disabled = false;
      });
      return b;
    }));
    list.querySelector('button')?.focus({ preventScroll: true });
  };
  apiGet('playlist/options?' + q({ id: song.videoId }), { fresh: true })
    .then(async (d) => {
      const playlists = d.playlists || [];
      // YouTube never ticks Liked Music in this list: whether it holds the song is its rating.
      const lm = playlists.find((p) => p.id === 'LM');
      if (lm) {
        if (!ratingOf(song)) {
          const r = await apiGet('song/rating?' + q({ id: song.videoId }), { fresh: true }).catch(() => null);
          if (r?.rating) ratingCache.set(song.videoId, r.rating);
        }
        lm.contains = ratingOf(song) === 'LIKE';
      }
      render(playlists);
    })
    .catch((e) => list.replaceChildren(el('p.err', e.message)));
}

/** Asks before something that can't be undone; resolves true to go ahead. */
function confirmDialog(title, text, okLabel) {
  return new Promise((resolve) => {
    let done = false;
    const finish = (v) => { if (done) return; done = true; close(); resolve(v); };
    const close = openDialog([
      el('h2', title),
      el('p', text),
      el('div.row-btns',
        el('button.btn', { type: 'button', onclick: () => finish(false) }, 'Cancel'),
        el('button.btn.danger', { type: 'button', onclick: () => finish(true) }, okLabel)),
    ], { onClose: () => { if (!done) { done = true; resolve(false); } } });
  });
}

/** A new, empty playlist; opens it. */
function openNewPlaylist() {
  const name = el('input.text-input', { type: 'text', maxLength: 150, placeholder: 'Playlist name', 'aria-label': 'Playlist name' });
  const create = async () => {
    const title = name.value.trim();
    if (!title) { name.focus(); return; }
    try {
      const r = await apiPost('playlist/create', { title });
      cache.delete('library?kind=playlists');
      close();
      toast(`Created “${title}”`);
      go(`#/playlist/VL${r.playlistId}`);
    } catch { /* toasted */ }
  };
  name.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); create(); } });
  const close = openDialog([
    el('h2', 'New playlist'),
    el('p.muted', 'Private: only you can see it. Add songs from their ⋮ menu.'),
    el('div.pl-new', name, el('button.btn.primary', { type: 'button', onclick: create }, 'Create')),
  ]);
}

function artistLinks(song) {
  const runs = (song.artistRuns || []).filter((r) => r.id);
  if (runs.length) return runs;
  return song.artistId ? [{ text: 'artist', id: song.artistId }] : [];
}

function collectionMenu(item) {
  return [
    { label: 'Play', icon: 'play', action: () => cmd.collection(item.id) },
    { label: 'Shuffle', icon: 'shuffle', action: () => cmd.collection(item.id, { shuffle: true }) },
    { label: 'Play next', icon: 'playNext', action: () => cmd.collection(item.id, { add: 'next' }) },
    { label: 'Add to queue', icon: 'addQueue', action: () => cmd.collection(item.id, { add: 'end' }) },
  ];
}

/* ================================================================ shared renderers */

/** An artist line where each linked artist navigates (Limusic's ArtistLine). */
function artistLine(text, runs, onNav) {
  const linked = (runs || []).filter((r) => r.id);
  if (!linked.length) return el('span', text || '');
  return el('span', runs.map((r) => r.id
    ? el('a.link', { href: `#/artist/${r.id}`, onclick: (e) => { e.stopPropagation(); onNav && onNav(); } }, r.text)
    : r.text));
}

function explicitBadge(on) { return on ? el('span.explicit', { title: 'Explicit' }, 'E') : null; }

function eq() { return el('span.eq', el('i'), el('i'), el('i')); }

function card(item) {
  const isSong = item.kind === 'song';
  // A radio mix (e.g. an artist mix `VLRDEM…` in the library) is endless: start it, don't open
  // it. YouTube Music's curated playlists are `VLRDCLAK…` too, and those are ordinary playlists.
  const radio = item.kind === 'playlist' && /^VLRD(?!CLAK)/.test(item.id) ? item.id.slice(2) : null;
  const open = () => {
    if (isSong) cmd.playSong(cardToSong(item));
    else if (radio) cmd.radio(radio);
    else go(`#/${item.kind}/${encodeURIComponent(item.id)}`);
  };
  const menuItems = isSong ? songMenu(cardToSong(item)) : item.kind === 'artist' || radio ? null : collectionMenu(item);
  return el(`div.card.${item.kind}`, {
    class: isSong && item.isVideo ? 'video' : '',
    tabindex: 0,
    onclick: open,
    oncontextmenu: menuItems ? (e) => { e.preventDefault(); openMenu({ x: e.clientX, y: e.clientY }, menuItems, item.title); } : null,
  },
  el('div.art',
    img(item.thumbnail, isSong && item.isVideo ? 320 : 226, '', ''),
    item.kind !== 'artist' && el('button.play', {
      type: 'button', title: 'Play', 'aria-label': `Play ${item.title}`,
      onclick: (e) => {
        e.stopPropagation();
        if (isSong) cmd.playSong(cardToSong(item));
        else if (radio) cmd.radio(radio);
        else cmd.collection(item.id);
      },
    }, icon('play')),
    menuItems && el('button.icon-btn.sm.menu-btn', {
      type: 'button', 'aria-label': 'More',
      onclick: (e) => { e.stopPropagation(); openMenu(e.currentTarget, menuItems, item.title); },
    }, icon('more', 'sm')),
  ),
  el('div.meta',
    el('div.t', el('span.ellipsis', item.title), explicitBadge(item.explicit)),
    item.subtitle && el('div.s', item.subtitle),
  ));
}

function shelf(title, items, { more, list = false } = {}) {
  const row = el('div.row', { class: list ? 'list-cols' : '' });
  for (const it of items) row.appendChild(list && it.kind === 'song' ? compactRow(it) : card(it));
  const scrollBy = (d) => row.scrollBy({ left: d * row.clientWidth * 0.85, behavior: 'smooth' });
  return el('section.shelf',
    el('div.shelf-head',
      el('h2', title),
      el('div.actions',
        more && el('a.more', { href: more }, 'More'),
        el('button.icon-btn.sm', { type: 'button', 'aria-label': 'Scroll left', onclick: () => scrollBy(-1) }, icon('left')),
        el('button.icon-btn.sm', { type: 'button', 'aria-label': 'Scroll right', onclick: () => scrollBy(1) }, icon('right')),
      )),
    row);
}

/**
 * Speed dial: the signed-in account's own shelf (what it plays most), as a block of tiles at the
 * top of home. Every tile starts something endless: a song its radio, an artist their radio, an
 * album or playlist plays and carries on with similar music.
 */
function speedDial(s) {
  const tile = (item) => {
    const isSong = item.kind === 'song';
    const radio = item.kind === 'playlist' && /^VLRD(?!CLAK)/.test(item.id) ? item.id.slice(2) : null;
    const play = async () => {
      if (isSong) return cmd.playSong(cardToSong(item));
      if (radio) return cmd.radio(radio);
      if (item.kind === 'artist') {
        const a = await apiGet('artist?' + q({ id: item.id })).catch(() => null);
        return a?.radioPlaylistId ? cmd.radio(a.radioPlaylistId) : go(`#/artist/${encodeURIComponent(item.id)}`);
      }
      return cmd.collection(item.id).then(() => toast('Playing'));
    };
    const menuItems = isSong ? songMenu(cardToSong(item)) : item.kind === 'artist' || radio ? null : collectionMenu(item);
    return el(`div.dial.${item.kind}`, {
      tabindex: 0, title: item.title,
      onclick: play,
      oncontextmenu: menuItems ? (e) => { e.preventDefault(); openMenu({ x: e.clientX, y: e.clientY }, menuItems, item.title); } : null,
    },
    img(item.thumbnail, 226, '', ''),
    el('div.cap', el('div.t.ellipsis', item.title), item.subtitle && el('div.s.ellipsis', item.subtitle)),
    el('span.go', icon('play', 'sm')));
  };
  return el('section.shelf.speed-dial',
    el('div.shelf-head', el('h2', s.title || 'Speed dial')),
    el('div.dial-grid', s.items.slice(0, 18).map(tile)));
}

/** Song cards in a home "quick picks" style list shelf. */
function compactRow(item) {
  const song = cardToSong(item);
  return trackRow(song, { onPlay: () => cmd.playSong(song), showAlbum: false, showDuration: false });
}

/**
 * A track row (Limusic's TrackRow). `numbered` shows the position instead of the art (albums).
 */
/** [menu]: (song, row) => extra items at the top of the row's menu (e.g. "Remove from playlist"). */
function trackRow(song, { index, numbered = false, onPlay, showAlbum = true, showDuration = true, menu } = {}) {
  const lead = el('div.lead',
    numbered ? el('span', String(index + 1)) : img(song.thumbnail, 44),
    eq(),
    el('span.hover-play', icon('play', 'sm')));
  const row = el('div.track', {
    class: [numbered && 'numbered', !showAlbum && 'no-album'].filter(Boolean).join(' '),
    dataset: { vid: song.videoId },
    tabindex: 0,
    onclick: onPlay,
    oncontextmenu: (e) => { e.preventDefault(); openMenu({ x: e.clientX, y: e.clientY }, songMenu(song, menu ? menu(song, row) : []), song.title); },
  },
  lead,
  el('div', { style: { minWidth: 0 } },
    el('div.title', el('span.ellipsis', song.title), explicitBadge(song.explicit)),
    el('div.sub.ellipsis', artistLine(song.artists, song.artistRuns)),
  ),
  showAlbum && el('div.album.ellipsis', song.album
    ? (song.albumId ? el('a.link', { href: `#/album/${song.albumId}`, onclick: (e) => e.stopPropagation() }, song.album) : song.album)
    : ''),
  // The duration column, empty when not shown: as `.dur` the narrow layout hides it with the
  // real ones (an unnamed cell there pushed the menu button onto a second line).
  el('div.dur', showDuration ? song.duration || '' : ''),
  el('button.icon-btn.sm.menu-btn', {
    type: 'button', 'aria-label': 'More',
    onclick: (e) => { e.stopPropagation(); openMenu(e.currentTarget, songMenu(song, menu ? menu(song, row) : []), song.title); },
  }, icon('more', 'sm')));
  return row;
}

function trackList(songs, opts = {}) {
  const box = el('div.tracks');
  songs.forEach((s, i) => box.appendChild(trackRow(s, {
    index: i,
    ...opts,
    onPlay: () => (opts.onPlayIndex ? opts.onPlayIndex(i) : cmd.playSongs(songs, i, opts.radio ? { radio: opts.radio } : {})),
  })));
  return box;
}

function loading() { return el('div.spinner', { role: 'status', 'aria-label': 'Loading' }); }

function errorState(e, retry) {
  return el('div.error-state',
    el('h2', 'Couldn’t load this'),
    el('div', e.message || String(e)),
    retry && el('button.btn', { type: 'button', onclick: retry }, 'Try again'));
}

/* ================================================================ router */

const routes = [
  [/^#?\/?$/, pageHome],
  [/^#\/search(?:\?(.*))?$/, pageSearch],
  [/^#\/searchmore\?(.*)$/, pageSearchMore],
  [/^#\/moods$/, pageMoods],
  [/^#\/album\/([^?]+)$/, pageAlbum],
  [/^#\/playlist\/([^?]+)$/, pagePlaylist],
  [/^#\/artist\/([^?]+)$/, pageArtist],
  [/^#\/grid\?(.*)$/, pageGrid],
  [/^#\/library(?:\?(.*))?$/, pageLibrary],
  [/^#\/connect$/, () => pageConnect()],
  [/^#\/settings$/, () => pageSettings()],
  [/^#\/players$/, () => pagePlayers()],
  [/^#\/sound$/, () => pageSound()],
];

let routeToken = 0;
const scrollMemory = new Map();

function go(hash) {
  closeNowPlaying();
  if (location.hash === hash) route();
  else location.hash = hash;
}

async function route() {
  const hash = location.hash || '#/';
  const token = ++routeToken;
  const page = $('#page');
  closeMenu();
  for (const a of $$('[data-nav]')) {
    const nav = a.dataset.nav;
    a.classList.toggle('active',
      (nav === 'home' && (hash === '#/' || hash === '')) ||
      (nav === 'search' && hash.startsWith('#/search')) ||
      (nav === 'moods' && hash.startsWith('#/moods')) ||
      (nav === 'library' && hash.startsWith('#/library')) ||
      (nav === 'connect' && hash.startsWith('#/connect')) ||
      (nav === 'settings' && hash.startsWith('#/settings')) ||
      (nav === 'players' && hash.startsWith('#/players')) ||
      (nav === 'sound' && hash.startsWith('#/sound')));
  }
  // Removing the focused element makes the TV's Chromium move focus to the first link on the
  // page (the sidebar), after our own restore. Park it on the container instead.
  if (TV && page.contains(document.activeElement)) $('#main').focus({ preventScroll: true });
  for (const [re, fn] of routes) {
    const m = re.exec(hash);
    if (!m) continue;
    page.replaceChildren(loading());
    try {
      // Raw groups: query-string routes parse with URLSearchParams, id routes decode themselves.
      const content = await fn(...m.slice(1));
      if (token !== routeToken) return;
      page.replaceChildren(content);
      $('#main').scrollTop = scrollMemory.get(hash) || 0;
      markCurrent();
      // The remote's focus was on the page that just went away: back where it was on this page
      // (Back), else on its main action.
      if (TV) requestAnimationFrame(() => {
        if (!focusLost() && $('#page').contains(document.activeElement)) return;
        const remembered = candidates().filter((n) => $('#page').contains(n))[focusMemory.get(hash)];
        if (remembered) focusEl(remembered); else focusFirst();
      });
    } catch (e) {
      if (token !== routeToken) return;
      console.error(e);
      page.replaceChildren(errorState(e, route));
    }
    return;
  }
  page.replaceChildren(errorState(new Error('Page not found'), () => go('#/')));
}

let lastHash = location.hash;
/** The phone layout (app.css): tab bar at the bottom, the queue full-screen. */
const PHONE_LAYOUT = matchMedia('(max-width: 760px)');
/**
 * Landscape: the queue opens beside the full-screen player (which makes room for it), so both can
 * be open. Portrait: one at a time, each taking the whole screen on a phone.
 */
const SIDE_BY_SIDE = matchMedia('(orientation: landscape)');
SIDE_BY_SIDE.addEventListener?.('change', () => {
  // Turned to portrait with both open: the player stays, the queue (now over it) closes.
  if (!SIDE_BY_SIDE.matches && npOpen && queueOpen) toggleQueue();
});
/** Per page: which item had the remote's focus, so Back returns to it. */
const focusMemory = new Map();
// Recorded as focus moves (by the time the hash changes, focus may already have left the item).
document.addEventListener('focusin', (e) => {
  if (!TV || !$('#page').contains(e.target)) return;
  const i = candidates().filter((n) => $('#page').contains(n)).indexOf(e.target);
  if (i >= 0) focusMemory.set(location.hash || '#/', i);
});
window.addEventListener('hashchange', () => {
  // A link followed from the queue (an artist, an album): on a phone the queue covers the page.
  if (queueOpen && PHONE_LAYOUT.matches) toggleQueue();
  scrollMemory.set(lastHash, $('#main').scrollTop);
  lastHash = location.hash;
  route();
});

/* ================================================================ pages */

let homeParams = null;

async function pageHome() {
  const data = await apiGet('home?' + q({ params: homeParams }));
  const root = el('div');
  if (data.chips?.length) {
    root.appendChild(el('div.chips',
      el('button.chip', { type: 'button', class: !homeParams ? 'active' : '', onclick: () => { homeParams = null; route(); } }, 'All'),
      data.chips.map((c) => el('button.chip', {
        type: 'button', class: homeParams === c.params ? 'active' : '',
        onclick: () => { homeParams = c.params; route(); },
      }, c.title))));
  }
  const addSections = (sections) => {
    for (const s of sections) {
      if (s.kind === 'speed_dial') {
        root.insertBefore(speedDial(s), root.querySelector('.shelf') || sentinel);
        continue;
      }
      const allSongs = s.items.every((i) => i.kind === 'song') && s.items.length >= 8 && !s.items.some((i) => i.isVideo);
      root.insertBefore(shelf(s.title, s.items, {
        list: allSongs,
        more: s.moreBrowseId ? '#/grid?' + q({ id: s.moreBrowseId, params: s.moreParams, title: s.title }) : null,
      }), sentinel);
    }
  };
  const sentinel = el('div', { style: { height: '1px' } });
  root.appendChild(sentinel);
  addSections(data.sections);
  if (!data.sections.length) root.insertBefore(el('div.error-state', 'YouTube Music returned an empty home feed.'), sentinel);

  // Infinite scroll through home continuations.
  let token = data.continuation;
  let busy = false;
  const io = new IntersectionObserver(async (entries) => {
    if (!entries.some((e) => e.isIntersecting) || busy || !token) return;
    busy = true;
    try {
      const more = await apiGet('home/more?' + q({ token }));
      token = more.continuation && more.continuation !== token ? more.continuation : null;
      addSections(more.sections);
      markCurrent();
    } catch (e) {
      token = null;
    } finally {
      busy = false;
    }
  }, { root: $('#main'), rootMargin: '600px' });
  io.observe(sentinel);
  return root;
}

function searchBox(initial = '') {
  const input = el('input', { type: 'search', placeholder: 'Search songs, albums, artists', value: initial, autocomplete: 'off', enterKeyHint: 'search', 'aria-label': 'Search' });
  const box = el('div.search-box', icon('search'), input);
  let sugg = null;
  let sel = -1;
  let entries = [];
  const close = () => { sugg?.remove(); sugg = null; sel = -1; entries = []; };
  const submit = (text) => { close(); input.blur(); if (text.trim()) go('#/search?' + q({ q: text.trim() })); };
  const highlight = () => entries.forEach((n, i) => n.classList.toggle('sel', i === sel));
  const load = debounce(async (text) => {
    if (!text.trim() || document.activeElement !== input) return close();
    try {
      const s = await apiGet('suggest?' + q({ q: text.trim() }));
      if (input.value !== text || document.activeElement !== input) return;
      close();
      if (!s.queries.length && !s.items.length) return;
      sugg = el('div.suggest',
        s.queries.map((t) => el('div.q', { onmousedown: (e) => { e.preventDefault(); input.value = t; submit(t); } }, icon('search', 'sm'), el('span.ellipsis', t))),
        s.items.map((it) => el('div.it', {
          class: it.kind,
          onmousedown: (e) => {
            e.preventDefault(); close();
            if (it.kind === 'song') cmd.playSong(cardToSong(it));
            else go(`#/${it.kind}/${encodeURIComponent(it.id)}`);
          },
        }, img(it.thumbnail, 36), el('div', { style: { minWidth: 0 } }, el('div.ellipsis', it.title), el('div.muted.ellipsis', { style: { fontSize: '12px' } }, it.subtitle || it.kind)))));
      entries = [...sugg.children];
      box.appendChild(sugg);
    } catch { /* typeahead is best-effort */ }
  }, 180);
  input.addEventListener('input', () => load(input.value));
  input.addEventListener('blur', () => setTimeout(close, 150));
  input.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowDown' && entries.length) { e.preventDefault(); sel = (sel + 1) % entries.length; highlight(); }
    else if (e.key === 'ArrowUp' && entries.length) { e.preventDefault(); sel = (sel - 1 + entries.length) % entries.length; highlight(); }
    else if (e.key === 'Enter') {
      e.preventDefault();
      if (sel >= 0 && entries[sel]) entries[sel].dispatchEvent(new MouseEvent('mousedown'));
      else submit(input.value);
    }
  });
  return { box, input };
}

async function pageSearch(query) {
  const params = new URLSearchParams(query || '');
  const text = params.get('q') || '';
  const { box, input } = searchBox(text);
  const root = el('div', box);
  if (!text) {
    setTimeout(() => input.focus(), 0);
    root.appendChild(await moodsContent());
    return root;
  }
  const r = await apiGet('search?' + q({ q: text }));
  const top = r.top[0];
  const songs = [...r.top.slice(1), ...r.songs].filter((i) => i.kind === 'song');
  const seen = new Set();
  const songRows = songs.filter((s) => !seen.has(s.id) && seen.add(s.id)).slice(0, 8).map(cardToSong);

  if (top || songRows.length) {
    const grid = el('div.top-result');
    if (top) {
      const isSong = top.kind === 'song';
      const topOpen = () => (isSong ? cmd.playSong(cardToSong(top)) : go(`#/${top.kind}/${encodeURIComponent(top.id)}`));
      // What a song row or an album card offers, here too: buttons for the usual, and the same
      // menu (the ⋯ button, a right click, a long press, the remote's held OK).
      const topSong = isSong ? cardToSong(top) : null;
      const radio = top.kind === 'playlist' && /^VLRD(?!CLAK)/.test(top.id);
      const topMenu = () => (isSong ? songMenu(topSong) : top.kind === 'artist' || radio ? null : collectionMenu(top));
      const hasMenu = !!topMenu();
      const act = (title, name, action) => el('button.icon-btn', {
        type: 'button', title, 'aria-label': title,
        onclick: (e) => { e.stopPropagation(); action(e); },
      }, icon(name, 'sm'));
      const addTop = (next) => (isSong ? cmd.add([topSong], next) : cmd.collection(top.id, { add: next ? 'next' : 'end' }));
      // Like, for a song when signed in: a toggle that shows the rating as it is now.
      let likeTop = null;
      if (isSong && account.status === 'signedIn') {
        likeTop = el('button.icon-btn', { type: 'button' });
        const paint = () => {
          const liked = ratingOf(topSong) === 'LIKE';
          likeTop.title = liked ? 'Liked: remove like' : 'Like';
          likeTop.setAttribute('aria-label', likeTop.title);
          likeTop.setAttribute('aria-pressed', String(liked));
          likeTop.replaceChildren(icon(liked ? 'thumbUp' : 'thumbUpOff', 'sm'));
        };
        likeTop.addEventListener('click', async (e) => {
          e.stopPropagation();
          const liked = ratingOf(topSong) === 'LIKE';
          const done = rateSong(topSong, liked ? 'INDIFFERENT' : 'LIKE');
          paint(); // at once; again after, in case it was refused and undone
          await done;
          paint();
        });
        paint();
      }
      grid.appendChild(el('div', el('div.shelf-head', el('h2', 'Top result')),
        el('div.top-card', {
          class: top.kind,
          onclick: topOpen,
          oncontextmenu: hasMenu ? (e) => { e.preventDefault(); openMenu({ x: e.clientX, y: e.clientY }, topMenu(), top.title); } : null,
        },
          img(top.thumbnail, 112),
          el('div', el('h2.ellipsis', top.title), el('div.muted.ellipsis', top.subtitle || top.kind)),
          el('div.top-actions',
            el('button.btn.primary', {
              type: 'button',
              onclick: (e) => {
                e.stopPropagation();
                if (isSong) cmd.playSong(topSong);
                else if (top.kind === 'artist') go(`#/artist/${top.id}`);
                else cmd.collection(top.id);
              },
            }, icon('play', 'sm'), top.kind === 'artist' ? 'Open' : 'Play'),
            hasMenu && act('Play next', 'playNext', () => addTop(true)),
            hasMenu && act('Add to queue', 'addQueue', () => addTop(false)),
            likeTop,
            isSong && account.status === 'signedIn' && act('Add to playlist', 'playlistAdd', () => openPlaylistPicker(topSong)),
            hasMenu && act('More', 'more', (e) => openMenu(e.currentTarget, topMenu(), top.title))))));
    }
    if (songRows.length) {
      grid.appendChild(el('div',
        el('div.shelf-head', el('h2', 'Songs'), el('a.more', { href: '#/searchmore?' + q({ q: text, cat: 'songs', title: 'Songs' }) }, 'Show all')),
        trackList(songRows, { showAlbum: false, onPlayIndex: (i) => cmd.playSong(songRows[i]) })));
    }
    root.appendChild(grid);
  }
  const more = (cat, title) => '#/searchmore?' + q({ q: text, cat, title });
  if (r.albums.length) root.appendChild(shelf('Albums', r.albums, { more: more('albums', 'Albums') }));
  if (r.artists.length) root.appendChild(shelf('Artists', r.artists, { more: more('artists', 'Artists') }));
  if (r.playlists.length) root.appendChild(shelf('Playlists', r.playlists, { more: more('playlists', 'Playlists') }));
  if (!top && !songRows.length && !r.albums.length && !r.artists.length && !r.playlists.length) {
    root.appendChild(el('div.error-state', el('h2', 'No results'), `Nothing found for “${text}”.`));
  }
  return root;
}

async function pageSearchMore(query) {
  const p = new URLSearchParams(query);
  const data = await apiGet('search/more?' + q({ q: p.get('q'), cat: p.get('cat') }));
  const root = el('div', el('h1.page-title', `${p.get('title') || 'Results'} for “${p.get('q')}”`));
  const songs = data.items.filter((i) => i.kind === 'song');
  if (songs.length === data.items.length && songs.length) {
    const rows = songs.map(cardToSong);
    root.appendChild(trackList(rows, { showAlbum: false, onPlayIndex: (i) => cmd.playSong(rows[i]) }));
  } else {
    root.appendChild(el('div.grid', data.items.map(card)));
  }
  return root;
}

async function moodsContent() {
  const data = await apiGet('moods');
  const root = el('div');
  for (const s of data.sections) {
    root.appendChild(el('section.shelf',
      el('div.shelf-head', el('h2', s.title)),
      el('div.moods', s.items.map((m) => el('a.mood', {
        href: '#/grid?' + q({ id: 'FEmusic_moods_and_genres_category', params: m.params, title: m.title }),
        style: { '--c': m.color },
      }, m.title)))));
  }
  return root;
}

async function pageMoods() {
  return el('div', el('h1.page-title', 'Moods & genres'), await moodsContent());
}

async function pageGrid(query) {
  const p = new URLSearchParams(query);
  const data = await apiGet('grid?' + q({ id: p.get('id'), params: p.get('params') }));
  const root = el('div', el('h1.page-title', p.get('title') || 'Browse'));
  if (!data.items.length) root.appendChild(el('div.error-state', 'Nothing here.'));
  root.appendChild(el('div.grid', data.items.map(card)));
  return root;
}

function heroActions(buttons) {
  return el('div.actions', buttons.filter(Boolean).map((b) => el(`button.btn${b.primary ? '.primary' : ''}`, { type: 'button', onclick: b.action, title: b.title }, icon(b.icon, 'sm'), b.label)));
}

function description(text) {
  if (!text) return null;
  const d = el('div.desc', { title: 'Show more' }, text);
  d.addEventListener('click', () => d.classList.toggle('open'));
  return d;
}

async function pageAlbum(id) {
  id = decodeURIComponent(id);
  const a = await apiGet('album?' + q({ id }));
  const radio = a.playlistId ? 'RDAMPL' + a.playlistId : null;
  const root = el('div',
    el('div.hero',
      img(a.thumbnail, 232, 'cover'),
      el('div.info',
        el('div.kind', a.subtitle || 'Album'),
        el('h1', a.title || ''),
        el('div.by', a.artistRuns?.length ? artistLine(a.artist, a.artistRuns) : (a.artistId ? el('a.link', { href: `#/artist/${a.artistId}` }, a.artist || '') : a.artist || '')),
        el('div.stats', a.secondSubtitle || ''),
        description(a.description),
        heroActions([
          { label: 'Play', icon: 'play', primary: true, action: () => cmd.playSongs(a.items, 0, { radio }) },
          { label: 'Shuffle', icon: 'shuffle', action: () => cmd.playSongs(a.items, 0, { shuffle: true, radio }) },
          radio && { label: 'Radio', icon: 'radio', action: () => cmd.radio(radio) },
          { label: 'Add to queue', icon: 'addQueue', action: () => cmd.add(a.items, false) },
        ]))),
    trackList(a.items, { numbered: true, showAlbum: false, radio }),
    (a.sections || []).map((s) => shelf(s.title, s.items, { more: s.moreBrowseId ? '#/grid?' + q({ id: s.moreBrowseId, params: s.moreParams, title: s.title }) : null })));
  return root;
}

async function pagePlaylist(id) {
  id = decodeURIComponent(id);
  const p = await apiGet('playlist?' + q({ id }));
  const songs = [...p.items];
  let token = p.continuation;
  const plId = id.replace(/^VL/, '');
  // Liked Music is edited by rating, not as a playlist.
  const liked = plId === 'LM';
  const ownList = liked || p.editable;
  const menu = (song, row) => {
    if (!ownList || (!liked && !song.setVideoId)) return [];
    return [{
      label: liked ? 'Remove from Liked songs' : 'Remove from this playlist', icon: 'playlistRemove',
      action: async () => {
        try {
          if (liked) {
            await rateSong(song, 'INDIFFERENT');
            if (ratingOf(song) !== 'INDIFFERENT') return; // refused (and toasted)
          } else await apiPost('playlist/remove', { playlistId: plId, videoId: song.videoId, setVideoId: song.setVideoId });
          const i = songs.indexOf(song);
          if (i >= 0) songs.splice(i, 1);
          // The next focusable row takes the remote's focus.
          const next = row.nextElementSibling || row.previousElementSibling;
          row.remove();
          if (TV && next) focusEl(next);
          cache.delete('playlist?' + q({ id }));
          if (!liked) toast('Removed from this playlist');
        } catch { /* toasted */ }
      },
    }];
  };
  const list = trackList(songs, { onPlayIndex: (i) => cmd.playSongs(songs, i), menu });
  const moreBox = el('div.load-more');
  const loadMore = async () => {
    if (!token) return;
    moreBox.replaceChildren(loading());
    try {
      const next = await apiGet('playlist/more?' + q({ token }));
      const start = songs.length;
      songs.push(...next.items);
      next.items.forEach((s, k) => list.appendChild(trackRow(s, { index: start + k, menu, onPlay: () => cmd.playSongs(songs, songs.indexOf(s)) })));
      token = next.continuation && next.continuation !== token ? next.continuation : null;
      markCurrent();
    } catch (e) {
      toast(e.message, true);
    }
    moreBox.replaceChildren(token ? el('button.btn', { type: 'button', onclick: loadMore }, 'Load more') : '');
  };
  if (token) moreBox.appendChild(el('button.btn', { type: 'button', onclick: loadMore }, 'Load more'));
  const remove = async () => {
    const ok = await confirmDialog('Delete playlist?', `“${p.title || 'This playlist'}” will be deleted from your YouTube Music account. This can’t be undone.`, 'Delete');
    if (!ok) return;
    try {
      await apiPost('playlist/delete', { playlistId: plId });
      cache.delete('library?kind=playlists');
      cache.delete('playlist?' + q({ id }));
      toast(`Deleted “${p.title || 'playlist'}”`);
      go('#/library?kind=playlists');
    } catch { /* toasted */ }
  };
  return el('div',
    el('div.hero',
      img(p.thumbnail, 232, 'cover'),
      el('div.info',
        el('div.kind', 'Playlist'),
        el('h1', p.title || ''),
        el('div.stats', p.subtitle || ''),
        description(p.description),
        heroActions([
          { label: 'Play', icon: 'play', primary: true, action: () => cmd.collection(id) },
          { label: 'Shuffle', icon: 'shuffle', action: () => cmd.collection(id, { shuffle: true }) },
          { label: 'Radio', icon: 'radio', action: () => cmd.radio('RDAMPL' + plId) },
          { label: 'Add to queue', icon: 'addQueue', action: () => cmd.collection(id, { add: 'end' }) },
          p.editable && !liked && { label: 'Delete', icon: 'trash', action: remove },
        ]))),
    songs.length ? list : el('div.error-state', 'This playlist is empty.'),
    moreBox);
}

async function pageArtist(id) {
  id = decodeURIComponent(id);
  const a = await apiGet('artist?' + q({ id }));
  const hero = el('div.artist-hero',
    el('h1', a.name || ''),
    el('div.stats', [a.subscribers, a.monthlyListeners].filter(Boolean).join(' • ')),
    heroActions([
      a.radioPlaylistId && { label: 'Radio', icon: 'radio', primary: true, action: () => cmd.radio(a.radioPlaylistId) },
      a.topSongsId && { label: 'Shuffle', icon: 'shuffle', primary: !a.radioPlaylistId, action: () => cmd.collection(a.topSongsId, { shuffle: true }) },
      a.topSongs.length && { label: 'Play top songs', icon: 'play', action: () => cmd.playSongs(a.topSongs, 0) },
    ]));
  if (a.thumbnail) hero.style.backgroundImage = `url("${thumb(a.thumbnail, 1200).replace(/"/g, '%22')}")`;
  const root = el('div', hero);
  if (a.topSongs.length) {
    root.appendChild(el('section.shelf',
      el('div.shelf-head', el('h2', 'Top songs'), a.topSongsId && el('a.more', { href: `#/playlist/${a.topSongsId}` }, 'Show all')),
      trackList(a.topSongs)));
  }
  for (const s of a.sections) {
    root.appendChild(shelf(s.title, s.items, {
      more: s.moreBrowseId ? '#/grid?' + q({ id: s.moreBrowseId, params: s.moreParams, title: `${a.name} · ${s.title}` }) : null,
    }));
  }
  if (a.description) root.appendChild(el('section.shelf', el('div.shelf-head', el('h2', 'About')), el('p.muted', { style: { maxWidth: '80ch', lineHeight: 1.6 } }, a.description)));
  return root;
}

/* ================================================================ player state */

let state = null;
const pos = { ms: 0, at: 0, playing: false, dur: 0 };
let seeking = false;
let volumeDragging = false;
let npOpen = false;
let queueOpen = false;
let lastQueueKey = '';
let lastNowKey = '';

function positionNow() {
  let ms = pos.ms;
  if (pos.playing && state && !state.buffering) ms += (performance.now() - pos.at) * (state.speed || 1);
  return pos.dur > 0 ? Math.min(ms, pos.dur) : ms;
}

let pageBuild = null;

/**
 * How much later than usual [s] arrived, in ms: the player went on meanwhile. The TV stamps each
 * state with its clock (serverTime); arrival minus that is the delay plus a fixed clock difference,
 * so its excess over the quickest recent answer is the extra delay (Wi-Fi power saving, a busy
 * network). The quickest one's own delay, a few ms on a LAN, can't be told apart and stays.
 */
const transit = (() => {
  let samples = []; // [arrived, arrived - serverTime]
  return {
    excess(s) {
      if (!(s.serverTime > 0)) return 0;
      const now = performance.now(), lag = now - s.serverTime;
      samples = samples.filter(([at]) => now - at < 120_000).slice(-40);
      samples.push([now, lag]);
      const extra = lag - Math.min(...samples.map(([, l]) => l));
      // Seconds late: more likely a clock that jumped (a phone waking up) than a slow answer.
      if (extra > 2000) { samples = [[now, lag]]; return 0; }
      return extra;
    },
    reset() { samples = []; },
  };
})();

function applyState(s) {
  // The TV runs another build than the one this page came from: load the new page (and stay where
  // we were). Once, so a mismatch that can't be fixed by reloading doesn't loop.
  if (s.build && pageBuild && s.build !== pageBuild && !sessionStorage.getItem('jt.reloadedFor.' + s.build)) {
    sessionStorage.setItem('jt.reloadedFor.' + s.build, '1');
    location.reload();
    return;
  }
  pageBuild = pageBuild || s.build;
  const first = !state;
  const restarted = state && s.epoch !== state.epoch;
  // Within one server run, an older poll may answer late. Across runs, versions start over.
  if (state && !restarted && s.version < state.version) return;
  if (restarted) {
    // A new server run: the queue, the account, everything may differ. Forget what was drawn.
    cache.clear();
    lastNowKey = '';
    lastQueueKey = '';
    npKey = '';
    transit.reset();
  }
  // A segment was just skipped (SponsorBlock): said once, on every page that sees it happen.
  if (s.skipped && !first && !restarted && s.skipped.at !== state.skipped?.at) toast(s.skipped.text);
  state = s;
  const late = transit.excess(s);
  pos.ms = s.positionMs + (s.playing && !s.buffering ? late : 0);
  pos.at = performance.now();
  pos.playing = !!s.playing;
  pos.dur = s.durationMs || 0;
  document.body.classList.toggle('no-bar', !s.current);
  document.body.classList.toggle('paused', !s.playing);
  document.body.classList.toggle('buffering', !!s.buffering);
  renderBar();
  if (npOpen) renderNowPlaying();
  if (queueOpen) renderQueue();
  renderAccount(s.account || { status: 'signedOut' });
  renderUpdate(s.update);
  renderWhere(s.settings);
  // Opened (or reloaded) straight on a page drawn from the state: it was drawn before the first
  // state came, with defaults in place of the TV's settings. Draw it again, now with them.
  if (first && /^#\/(settings|sound)$/.test(location.hash)) route();
  phoneControls.sync();
  viz.refresh();
  lyricsView.settingsChanged();
  preloadAdjacentCovers(s);
  markCurrent();
  const c = s.current;
  document.title = c ? `${s.playing ? '▶ ' : ''}${c.title} · ${c.artists} — Lune` : 'Lune';
}

/**
 * The next and previous songs' covers, fetched ahead at the very addresses the full-screen player
 * and the bar will ask for (the TV's image proxy answers them cacheable), so a track change, or a
 * swipe, shows the new cover at once and the backdrop can cross-fade straight away.
 */
const preloaded = new Map(); // url -> Image (held, so the fetch isn't dropped half way)

function preloadAdjacentCovers(s) {
  const list = s.queue || [];
  const at = list.findIndex((it) => it.index === s.index);
  if (at < 0) return;
  for (const it of [list[at + 1], list[at - 1]]) {
    if (!it?.thumbnail) continue;
    for (const url of [proxied(sized(it.thumbnail, 520)), proxied(sized(it.thumbnail, 50))]) {
      if (preloaded.has(url)) continue;
      const im = new Image();
      im.decoding = 'async';
      im.src = url;
      // Decoded too, not just downloaded: the decode is the part a slow TV box notices.
      im.decode?.().catch(() => {});
      preloaded.set(url, im);
    }
  }
  // Keep the last few only.
  while (preloaded.size > 12) preloaded.delete(preloaded.keys().next().value);
}

function markCurrent() {
  const vid = state?.current?.videoId;
  for (const r of $$('.track[data-vid]')) r.classList.toggle('is-current', r.dataset.vid === vid);
}

/**
 * The state feed: a long poll the TV holds up to 25 s until something changes. A poll that
 * outlives that by far hangs on a connection that died without saying so (the TV restarted, the
 * phone slept or changed network): it is given up and the next one asks fresh. Coming back to
 * the page, or the network coming back, asks at once rather than waiting out a stale poll.
 */
let pollAbort = null;
let pollFresh = false;

function pollNow() {
  pollFresh = true;
  pollAbort?.abort();
}

async function pollLoop() {
  let v = null;
  let failures = 0;
  for (;;) {
    if (pollFresh) { v = null; pollFresh = false; }
    const ctl = new AbortController();
    pollAbort = ctl;
    const timer = setTimeout(() => ctl.abort(), 35_000);
    try {
      const r = await fetch('/api/state' + (v != null ? `?v=${v}` : ''), { cache: 'no-store', signal: ctl.signal });
      if (!r.ok) throw new Error(`HTTP ${r.status}`);
      const s = await r.json();
      v = s.version;
      failures = 0;
      setConn('online');
      applyState(s);
    } catch (e) {
      v = null;
      if (pollFresh) continue; // aborted on purpose: ask again straight away
      failures++;
      // One timeout can be a slow network; show the outage once it persists.
      if (failures > 1 || e.name !== 'AbortError') setConn('offline');
      // Quick retries first (a restarting TV is back in seconds), then every 5 s.
      await sleep(Math.min(5000, 500 * failures));
    } finally {
      clearTimeout(timer);
    }
  }
}

document.addEventListener('visibilitychange', () => { if (!document.hidden) pollNow(); });
window.addEventListener('online', pollNow);
window.addEventListener('pageshow', (e) => { if (e.persisted) pollNow(); }); // back from the bfcache

function setConn(kind) {
  const c = $('#conn');
  c.className = 'conn ' + kind;
  c.textContent = kind === 'online' ? 'Connected' : 'Reconnecting…';
}

/* ================================================================ player bar */

function seekBar(cls) {
  const range = el('input', { type: 'range', min: 0, max: 1000, value: 0, 'aria-label': 'Seek', class: cls });
  const cur = el('span', '0:00');
  const total = el('span', '0:00');
  range.addEventListener('input', () => {
    seeking = true;
    cur.textContent = fmt((range.value / 1000) * pos.dur);
    range.style.setProperty('--p', range.value / 10 + '%');
  });
  range.addEventListener('change', async () => {
    const ms = (range.value / 1000) * pos.dur;
    pos.ms = ms; pos.at = performance.now();
    try { await cmd.seek(ms); } finally { seeking = false; }
  });
  return { node: el('div.seek', cur, range, total), range, cur, total };
}

/**
 * Volume: a mute button and a slider. [collapsible]: only the button shows until it is clicked
 * (or OK'd on the remote); the slider then opens, and closes again once focus leaves it or it
 * has been left alone for a few seconds. While open, the button mutes.
 */
function volumeControl({ collapsible = false } = {}) {
  const range = el('input', { type: 'range', min: 0, max: 100, value: state?.volume ?? 50, 'aria-label': 'Volume' });
  const btn = el('button.icon-btn.sm', { type: 'button', 'aria-label': collapsible ? 'Volume' : 'Mute' });
  const node = el('div.volume', { class: collapsible ? 'collapsible' : '' }, btn, range);
  let before = 50;
  let closeTimer = 0;
  const isOpen = () => !collapsible || node.classList.contains('open');
  const close = () => { clearTimeout(closeTimer); node.classList.remove('open'); };
  const keepOpen = () => {
    clearTimeout(closeTimer);
    closeTimer = setTimeout(() => { if (!node.contains(document.activeElement)) close(); }, 4000);
  };
  const open = () => {
    node.classList.add('open');
    keepOpen();
    // On the remote, Left/Right should adjust straight away.
    if (TV) range.focus({ preventScroll: true });
  };
  const send = debounce((v) => cmd.volume(v).finally(() => { volumeDragging = false; }), 120);
  range.addEventListener('input', () => {
    volumeDragging = true;
    range.style.setProperty('--p', range.value + '%');
    btn.replaceChildren(icon(+range.value === 0 ? 'volumeOff' : 'volume'));
    send(+range.value);
    if (collapsible) keepOpen();
  });
  btn.addEventListener('click', () => {
    if (!isOpen()) return open();
    const v = +range.value > 0 ? (before = +range.value, 0) : before || 50;
    range.value = v;
    range.dispatchEvent(new Event('input'));
  });
  if (collapsible) {
    // Closed, the slider isn't a stop for the remote; leaving the control closes it.
    node.addEventListener('focusout', (e) => { if (!node.contains(e.relatedTarget)) close(); });
    node.addEventListener('pointerdown', keepOpen);
  }
  const sync = () => {
    if (volumeDragging || !state) return;
    range.value = state.volume;
    range.style.setProperty('--p', state.volume + '%');
    btn.replaceChildren(icon(state.volume === 0 ? 'volumeOff' : 'volume'));
  };
  return { node, sync };
}

function transportButtons(big = false) {
  const s = state || {};
  const repeatIcon = s.repeat === 'one' ? 'repeatOne' : 'repeat';
  const nextRepeat = { off: 'all', all: 'one', one: 'off' }[s.repeat || 'off'];
  return el('div.buttons',
    el('button.icon-btn.hide-sm', { type: 'button', class: s.shuffle ? 'on' : '', title: 'Shuffle', 'aria-pressed': !!s.shuffle, onclick: () => cmd.shuffle(!s.shuffle) }, icon('shuffle')),
    el('button.icon-btn', { type: 'button', title: 'Previous', class: big ? '' : 'hide-sm', onclick: cmd.prev }, icon('prev')),
    el('button.play-btn', { type: 'button', class: big ? 'big' : '', title: s.playing ? 'Pause' : 'Play', onclick: cmd.toggle }, icon(s.playing ? 'pause' : 'play', big ? 'lg' : '')),
    el('button.icon-btn', { type: 'button', title: 'Next', onclick: cmd.next }, icon('next')),
    el('button.icon-btn.hide-sm', { type: 'button', class: s.repeat !== 'off' ? 'on' : '', title: `Repeat: ${s.repeat}`, onclick: () => cmd.repeat(nextRepeat) }, icon(repeatIcon)));
}

let barParts = null;

function renderBar() {
  const bar = $('#bar');
  const c = state?.current;
  bar.hidden = !c;
  if (!c) return;
  const key = JSON.stringify([c.videoId, state.playing, state.shuffle, state.repeat, state.autoplay, queueOpen, state.buffering, ratingOf(c), account.status]);
  if (barParts && key === lastNowKey) { barParts.vol.sync(); return; }
  lastNowKey = key;
  const seek = seekBar();
  const vol = volumeControl();
  const progress = el('i');
  bar.replaceChildren(
    el('div.bar-progress', progress),
    el('div.now',
      img(c.thumbnail, 50, 'art', ''),
      el('div.txt', { onclick: openNowPlaying, tabindex: 0, role: 'button', title: 'Now playing' },
        el('div.t', el('span.ellipsis', c.title), explicitBadge(c.explicit), c.autoplay && el('span.muted', { title: 'Added by autoplay' }, icon('infinity', 'sm'))),
        el('div.a.ellipsis', artistLine(c.artists, c.artistRuns))),
      ratingButtons(c)),
    el('div.transport', transportButtons(), seek.node),
    el('div.side',
      el('a.icon-btn', { href: '#/sound', class: soundChanged(state) ? 'on' : '', title: 'Sound: tempo, pitch, reverb, surround' }, icon('tune')),
      el('button.icon-btn', { type: 'button', class: state.autoplay ? 'on' : '', title: `Autoplay ${state.autoplay ? 'on' : 'off'}`, onclick: () => cmd.autoplay(!state.autoplay) }, icon('infinity')),
      vol.node,
      el('button.icon-btn', { type: 'button', class: queueOpen ? 'on' : '', title: 'Queue', onclick: toggleQueue }, icon('queue'))));
  $('.now .art', bar).addEventListener('click', openNowPlaying);
  barParts = { seek, vol, progress };
  vol.sync();
}

/** 60fps-ish position updates without re-rendering. */
function frame() {
  if (state?.current) {
    const ms = positionNow();
    const pct = pos.dur > 0 ? (ms / pos.dur) * 1000 : 0;
    // Only touch the DOM when something visible changed: rewriting the same text or value every
    // frame costs a style and layout pass each time, which a TV box can't spare.
    const step = Math.round(pct);
    const cur = fmt(ms), total = fmt(pos.dur);
    for (const parts of [npOpen ? npParts?.seek : barParts?.seek]) {
      if (!parts || seeking) continue;
      if (parts.step !== step) {
        parts.step = step;
        parts.range.value = step;
        parts.range.style.setProperty('--p', step / 10 + '%');
      }
      if (parts.cur.textContent !== cur) parts.cur.textContent = cur;
      if (parts.total.textContent !== total) parts.total.textContent = total;
    }
    if (npOpen) lyricsView.tick(ms);
    if (barParts && !npOpen && barParts.step !== step) {
      barParts.step = step;
      barParts.progress.style.width = step / 10 + '%';
    }
  }
  requestAnimationFrame(frame);
}

/* ================================================================ now playing */

// Built once and kept: the background, the visualiser and the cover persist while the controls
// re-render on state changes, so the animations run on and a new track can cross-fade in.

let npParts = null;
let npKey = '';
let npTrack = '';
let np = null;
let npShiftTimer = 0;

function npShell() {
  if (np) return np;
  np = {
    bg: el('div.np-bg'),
    viz: el('canvas.viz', { 'aria-hidden': 'true' }),
    art: el('div.np-art'),
    meta: el('div.meta'),
    controls: el('div.np-controls'),
    // The line being sung, under the cover (Limusic's CoverLyric); opens the lyrics.
    lyricLine: el('button.cover-lyric', { type: 'button', hidden: true, title: 'Lyrics', onclick: () => lyricsView.toggle(true) }),
    lyrics: el('div.np-lyrics'),
    accent: [236, 72, 110],
  };
  const box = $('#np');
  box.tabIndex = -1;
  box.replaceChildren(np.bg, np.viz,
    el('div.np-inner',
      el('button.icon-btn.close', { type: 'button', 'aria-label': 'Close', onclick: closeNowPlaying }, icon('down')),
      el('div.np-main', np.art, np.lyricLine, np.meta, np.controls),
      np.lyrics));
  coverSwipe(np.art);
  lyricsView.restore();
  return np;
}

function openNowPlaying() {
  if (!state?.current) return;
  // Phones held upright: the queue covers the whole screen, above the player; it would hide it (and
  // the bar, which the player replaces). Opening the player puts it on top. (Its Queue tab brings
  // it back.) In landscape the queue stays, beside the player.
  if (queueOpen && PHONE_LAYOUT.matches && !SIDE_BY_SIDE.matches) toggleQueue();
  npOpen = true;
  npShell();
  $('#np').hidden = false;
  document.body.classList.add('np-open');
  screenAwake.set(true);
  npKey = '';
  renderNowPlaying();
  lyricsView.enter();
  viz.start();
  // Against OLED burn-in: every so often the backdrop glides to a slightly different spot
  // (a few percent; it has 15 % to spare on each side). Still in between, so it costs nothing.
  clearInterval(npShiftTimer);
  // (On the TV it can be switched off in Settings.)
  const shift = () => np.bg.style.setProperty('--shift', TV && tvSettings().tvBurnIn === false ? '0 0'
    : `${(Math.random() * 8 - 4).toFixed(2)}% ${(Math.random() * 8 - 4).toFixed(2)}%`);
  shift();
  npShiftTimer = setInterval(shift, 50_000);
  if (TV) focusEl($('#np .play-btn'));
}

/**
 * Keeps the screen on (no sleep, no screensaver) while the full-screen player is open: through the
 * app (`JTApp`, see MainActivity) where there is one, else the browser's Screen Wake Lock, which
 * the browser drops whenever the page is hidden, so it is asked for again when it shows.
 */
const screenAwake = (() => {
  let wanted = false;
  let lock = null;
  const acquire = async () => {
    if (!wanted || lock || document.hidden || !navigator.wakeLock) return;
    try {
      lock = await navigator.wakeLock.request('screen');
      lock.addEventListener('release', () => { lock = null; });
      if (!wanted) { lock.release().catch(() => {}); lock = null; }
    } catch { lock = null; }
  };
  document.addEventListener('visibilitychange', acquire);
  return {
    set(on) {
      wanted = on;
      if (window.JTApp) { try { window.JTApp.keepScreenOn(on); } catch { /* not ours */ } return; }
      if (on) acquire();
      else if (lock) { lock.release().catch(() => {}); lock = null; }
    },
  };
})();

function closeNowPlaying() {
  if (!npOpen) return;
  npOpen = false;
  screenAwake.set(false);
  viz.stop();
  clearInterval(npShiftTimer);
  $('#np').hidden = true;
  document.body.classList.remove('np-open');
  npParts = null;
}

function renderNowPlaying() {
  const c = state?.current;
  if (!c) return closeNowPlaying();
  npShell();
  if (c.videoId !== npTrack) {
    npTrack = c.videoId;
    showTrackArt(c);
    np.meta.replaceChildren(
      el('h1', c.title),
      el('div.a', artistLine(c.artists, c.artistRuns, closeNowPlaying),
        c.album && ' • ',
        c.album && (c.albumId ? el('a.link', { href: `#/album/${c.albumId}`, onclick: closeNowPlaying }, c.album) : c.album)));
    np.meta.classList.remove('swap');
    void np.meta.offsetWidth; // restart the fade-in
    np.meta.classList.add('swap');
    lyricsView.load(c);
  }
  const key = JSON.stringify([c.videoId, state.playing, state.shuffle, state.repeat, state.error, state.buffering, state.autoplay, ratingOf(c), account.status]);
  if (key === npKey) { npParts?.vol.sync(); return; }
  npKey = key;
  // The remote's focus is on a control about to be replaced: put it back on its successor.
  const controlsBefore = TV ? candidates().filter((n) => np.controls.contains(n)) : [];
  const focused = controlsBefore.indexOf(document.activeElement);
  if (focused >= 0) $('#np').focus({ preventScroll: true });
  const seek = seekBar();
  const vol = volumeControl({ collapsible: true });
  np.controls.replaceChildren(
    seek.node,
    transportButtons(true),
    el('div.buttons',
      vol.node,
      ratingButtons(c, { dislike: true }),
      el('button.icon-btn', { type: 'button', class: state.autoplay ? 'on' : '', title: 'Autoplay', onclick: () => cmd.autoplay(!state.autoplay) }, icon('infinity')),
      el('button.icon-btn.ly-toggle', { type: 'button', class: lyricsView.isOpen ? 'on' : '', title: 'Lyrics', onclick: () => lyricsView.toggle() }, icon('lyrics')),
      // Landscape: the queue opens beside the player; upright, the queue takes its place.
      el('button.icon-btn', {
        type: 'button', class: queueOpen ? 'on' : '', title: 'Queue',
        onclick: () => { if (!SIDE_BY_SIDE.matches) closeNowPlaying(); toggleQueue(); },
      }, icon('queue')),
      phoneControls.supported && el('button.icon-btn', {
        type: 'button', class: phoneControls.enabled ? 'on' : '',
        title: phoneControls.enabled ? 'Controls in this device’s notifications: on' : 'Controls in this device’s notifications: off',
        onclick: (e) => {
          phoneControls.setEnabled(!phoneControls.enabled);
          e.currentTarget.classList.toggle('on', phoneControls.enabled);
          e.currentTarget.replaceChildren(icon(phoneControls.enabled ? 'notify' : 'notifyOff'));
        },
      }, icon(phoneControls.enabled ? 'notify' : 'notifyOff')),
      el('button.icon-btn', { type: 'button', title: 'More', onclick: (e) => openMenu(e.currentTarget, songMenu(c), c.title) }, icon('more'))),
    // (replaceChildren would write a missing error out as the text "undefined")
    state.error ? el('div.np-error', state.error) : '');
  npParts = { seek, vol };
  vol.sync();
  if (focused >= 0) {
    const after = candidates().filter((n) => np.controls.contains(n));
    const n = after[Math.min(focused, after.length - 1)];
    if (n) n.focus({ preventScroll: true });
  }
}

/**
 * A new cover slides in over the old one, and the blurred backdrop cross-fades to its colours.
 * The backdrop is the cover drawn tiny and stretched (smooth, and cheap to animate on a TV box,
 * unlike a CSS blur), and it drifts slowly in the background.
 */
function showTrackArt(c) {
  viz.settle(1800);
  const cover = img(c.thumbnail, 520, 'cover', '');
  cover.draggable = false;
  // After a swipe to the previous track, the new cover comes in from the side it was pulled to.
  const wrap = el('div.cover-wrap.enter', { class: swipedBack ? 'from-left' : '' }, cover);
  swipedBack = false;
  for (const old of [...np.art.children]) {
    old.classList.remove('enter');
    old.classList.add('leave');
    setTimeout(() => old.remove(), 900);
  }
  np.art.appendChild(wrap);
  const backdrop = el('canvas', { width: 40, height: 40 });
  np.bg.appendChild(backdrop);
  const ready = () => {
    try {
      const g = backdrop.getContext('2d');
      g.filter = 'blur(2px) saturate(1.6)';
      g.drawImage(cover, -4, -4, 48, 48);
      g.filter = 'none';
      g.fillStyle = 'rgba(0,0,0,.42)';
      g.fillRect(0, 0, 40, 40);
    } catch { /* a cover that failed to load: keep the dark backdrop */ }
    np.accent = accentOf(cover) || np.accent;
    requestAnimationFrame(() => backdrop.classList.add('on'));
    for (const old of [...np.bg.children]) {
      if (old === backdrop) continue;
      old.classList.remove('on');
      setTimeout(() => old.remove(), 1600);
    }
  };
  if (cover.complete && cover.naturalWidth) ready();
  else {
    cover.addEventListener('load', ready, { once: true });
    // No artwork at all: fade the old backdrop out anyway.
    if (!c.thumbnail) ready();
  }
}

/** The cover's most vivid colour, for the visualiser. Null when it can't be read. */
function accentOf(image) {
  try {
    const cv = document.createElement('canvas');
    cv.width = cv.height = 12;
    const g = cv.getContext('2d');
    g.drawImage(image, 0, 0, 12, 12);
    const d = g.getImageData(0, 0, 12, 12).data; // throws for covers that came straight from Google
    let best = null, bestScore = -1;
    for (let i = 0; i < d.length; i += 4) {
      const r = d[i], gg = d[i + 1], b = d[i + 2];
      const max = Math.max(r, gg, b), min = Math.min(r, gg, b);
      const score = (max - min) * (max / 255); // saturation × brightness
      if (score > bestScore) { bestScore = score; best = [r, gg, b]; }
    }
    if (!best || bestScore < 25) return null;
    // Lift it so it glows on the dark backdrop.
    const m = Math.max(...best);
    return best.map((v) => Math.min(255, Math.round((v / m) * 255 * 0.9 + 25)));
  } catch {
    return null;
  }
}

// --- swipe the cover: left for the next track, right for the previous one ----------------------

let swipedBack = false;

function coverSwipe(area) {
  let s = null;
  const current = () => [...area.children].reverse().find((n) => !n.classList.contains('leave'));
  const reset = (wrap) => {
    wrap.classList.remove('dragging');
    wrap.style.translate = wrap.style.rotate = wrap.style.opacity = '';
  };
  area.addEventListener('pointerdown', (e) => {
    if (e.button !== 0 || !state?.current) return;
    const wrap = current();
    if (wrap) s = { x: e.clientX, y: e.clientY, t: performance.now(), id: e.pointerId, wrap, dragging: false, dx: 0 };
  });
  area.addEventListener('pointermove', (e) => {
    if (!s || e.pointerId !== s.id) return;
    const dx = e.clientX - s.x, dy = e.clientY - s.y;
    if (!s.dragging) {
      if (Math.abs(dx) < 8) return;
      if (Math.abs(dy) > Math.abs(dx)) { s = null; return; } // a vertical gesture: not ours
      s.dragging = true;
      area.setPointerCapture(e.pointerId);
      s.wrap.classList.add('dragging');
    }
    s.dx = dx;
    s.wrap.style.translate = `${dx}px 0`;
    s.wrap.style.rotate = `${(dx / 40).toFixed(2)}deg`;
    s.wrap.style.opacity = String(Math.max(0.3, 1 - Math.abs(dx) / (area.clientWidth * 1.4)));
  });
  const end = (e) => {
    if (!s || e.pointerId !== s.id) return;
    const { wrap, dx, t, dragging } = s;
    s = null;
    if (!dragging) return;
    wrap.classList.remove('dragging');
    const w = area.clientWidth;
    const speed = Math.abs(dx) / Math.max(1, performance.now() - t); // px per ms
    if (Math.abs(dx) < w * 0.28 && !(speed > 0.6 && Math.abs(dx) > 30)) return reset(wrap); // spring back
    const next = dx < 0;
    const track = npTrack;
    swipedBack = !next;
    wrap.style.translate = `${next ? -w * 1.3 : w * 1.3}px 0`;
    wrap.style.rotate = `${next ? -12 : 12}deg`;
    wrap.style.opacity = '0';
    (next ? cmd.next() : cmd.prevTrack()).catch(() => {});
    // Nothing to go to (end of the queue): bring the cover back.
    setTimeout(() => {
      if (npTrack === track && wrap.isConnected) { swipedBack = false; reset(wrap); }
    }, 1500);
  };
  area.addEventListener('pointerup', end);
  area.addEventListener('pointercancel', end);
}

// --- lyrics (Limusic's CoverLyric line and LyricsView) ---------------------------------------
// YouTube Music's own synced lyrics where it has them, else LRCLIB's (the TV looks them up). The
// line being sung shows under the cover; the lyrics button (or that line) opens the whole text
// beside the cover, the current line lit and kept in view. Tapping a line seeks to it.

const OFFSET_MAX = 2000, OFFSET_STEP = 100; // lyrics timing, ms (AppSettings.LYRICS_OFFSET_MAX)
const LYRICS_OFFSET_DEFAULT = 400; // AppSettings.LYRICS_OFFSET_DEFAULT: until set, 0.4 s earlier

function offsetText(ms) {
  if (Math.abs(ms) < 1) return 'In sync';
  return `${(Math.abs(ms) / 1000).toFixed(1)} s ${ms > 0 ? 'earlier' : 'later'}`;
}

/*
 * Held notes, as in Limusic (ui/src/lib/lyricmotion.ts `letters`, `glowing`; layout.css
 * `lyric-held`, `lyric-halo`): a word sung for a second or more is split into its letters, each
 * with an equal share of the word's time. As the singer reaches a letter it crests (lifts and grows
 * a little, then settles) and glows; the glow stays until just after the word ends, then fades.
 * Only for 2–12 letters of a script whose letters stand apart (Latin, Greek, Cyrillic); others
 * light whole.
 */
const HELD_MS = 1000;
const HELD_MAX_LETTERS = 12;
const HELD_GLOW_AFTER_MS = 150;
// Built at run time: an engine without Unicode property escapes would reject the whole script.
const HELD_SEPARABLE = (() => {
  try { return new RegExp('^[\\p{Script=Latin}\\p{Script=Greek}\\p{Script=Cyrillic}\\p{M}\\p{N}\\p{P}]+$', 'u'); } catch { return null; }
})();
const graphemes = typeof Intl !== 'undefined' && Intl.Segmenter ? new Intl.Segmenter(undefined, { granularity: 'grapheme' }) : null;

/** A held word's letters, `[start, end, text]` each; null for a word that lights whole. */
function heldLetters(s, e, text) {
  const t = String(text).trimEnd();
  const span = e - s;
  if (!HELD_SEPARABLE || !(span >= HELD_MS) || !HELD_SEPARABLE.test(t)) return null;
  const parts = graphemes ? Array.from(graphemes.segment(t), (x) => x.segment) : Array.from(t);
  if (parts.length < 2 || parts.length > HELD_MAX_LETTERS) return null;
  return parts.map((p, i) => [s + (span * i) / parts.length, s + (span * (i + 1)) / parts.length, p]);
}

/**
 * A held word: its letter spans (`.lt`, timed) in one unbreakable box (`.hw`), then whatever space
 * followed it. Each letter is an inline-block (so it can crest), and a line may break between any
 * two of those: without the box, a narrow line put one letter on each line.
 */
function heldWordNodes(letters, text) {
  const rest = String(text).slice(String(text).trimEnd().length);
  return [el('span.hw', letters.map(([s, e, p]) => el('span.lt', { 'data-s': s, 'data-e': e }, p))), rest];
}

/**
 * Crest and glow a held word's letters at [t] ms: `sung` from the letter's start (which runs the
 * crest once), `lit` (the glow) from then until just after the word ends. Touches a letter only
 * when its state changes.
 */
function heldTick(letterNodes, wordEnd, t) {
  for (const n of letterNodes) {
    const s = +n.dataset.s;
    const sung = t >= s;
    const lit = sung && t < wordEnd + HELD_GLOW_AFTER_MS;
    if (sung !== n.classList.contains('sung')) n.classList.toggle('sung', sung);
    if (lit !== n.classList.contains('lit')) n.classList.toggle('lit', lit);
  }
}

const lyricsView = (() => {
  const LEAD_MS = 200; // light a line a moment early: it reads as on time
  const asked = new Map(); // videoId -> Promise<lyrics | null>
  let shown = null; // { id, lyrics } (lyrics undefined while loading)
  let nodes = [];
  let wordNodes = []; // per line: its word spans, or null for a line timed only as a whole
  let wordState = []; // the active line's words: 0 not sung, 1 being sung, 2 sung
  let inGap = false;
  let active = -2;
  let open = false;
  let userScrolledAt = 0;

  /** The TV's lyrics timing (AppSettings.lyricsOffsetMs, set in Settings): ms to show them earlier. */
  const offset = () => tvSettings().lyricsOffset ?? LYRICS_OFFSET_DEFAULT;

  function ask(c) {
    if (!asked.has(c.videoId)) {
      const params = { id: c.videoId, title: c.title, artists: c.artists || '', album: c.album || '' };
      if (state?.durationMs > 0) params.duration = Math.round(state.durationMs / 1000);
      const p = apiGet('lyrics?' + q(params), { fresh: true })
        .then((d) => d.lyrics || null)
        .catch(() => { asked.delete(c.videoId); return null; });
      asked.set(c.videoId, p);
      if (asked.size > 60) asked.delete(asked.keys().next().value);
    }
    return asked.get(c.videoId);
  }

  function load(c) {
    shown = { id: c.videoId, lyrics: undefined };
    render();
    ask(c).then((l) => {
      if (shown?.id !== c.videoId) return;
      shown.lyrics = l;
      render();
      choose();
    });
  }

  /**
   * Lyrics or the cover, picked for the song: entering the full screen, and at each new song after
   * that, the lyrics open where there are any (words to read, not an instrumental) and the cover
   * shows where there aren't. Until the user opens or closes them by hand: then that holds until
   * the full screen is next opened.
   */
  let auto = false;
  function choose() {
    const l = shown?.lyrics;
    if (!auto || l === undefined) return; // still looking: decided when they come
    toggle(!!l && !l.instrumental && l.lines.length > 0);
  }

  const synced = () => !!shown?.lyrics?.synced && shown.lyrics.lines.length > 0;

  function render() {
    active = -2;
    nodes = [];
    wordNodes = [];
    const l = shown?.lyrics;
    let body;
    if (l === undefined) body = [el('div.ly-state', el('span.spinner'), 'Looking for lyrics…')];
    else if (l?.instrumental) body = [el('div.ly-state', '♪ Instrumental ♪')];
    else if (!l || !l.lines.length) body = [el('div.ly-state', 'No lyrics for this song')];
    else {
      nodes = l.lines.map((ln) => {
        // Word-timed lines are built of their words (`w`: [start, end, text, bg?]), so each can light.
        const words = l.synced && ln.w?.length
          ? ln.w.map(([s, e, text, bg]) => {
            const held = heldLetters(s, e, text);
            return held
              ? el('span.w.held', { class: bg ? 'bg' : '', 'data-s': s, 'data-e': e }, heldWordNodes(held, text))
              : el('span.w', { class: bg ? 'bg' : '', 'data-s': s, 'data-e': e }, text);
          })
          : null;
        wordNodes.push(words);
        return el('p.ly', {
          class: l.synced ? '' : 'plain',
          onclick: l.synced && ln.t != null ? () => { userScrolledAt = 0; cmd.seek(Math.max(0, ln.t - offset())); } : null,
        }, words || ln.text || '♪');
      });
      body = [el('div.ly-pad'), ...nodes, el('div.ly-pad'), el('div.ly-source', `Lyrics from ${l.source}`)];
    }
    np.lyrics.replaceChildren(...body);
    np.lyrics.classList.toggle('synced', synced());
    np.lyricLine.hidden = !synced();
    np.lyricLine.replaceChildren(el('span', ''));
    if (synced()) tick(positionNow(), true);
  }

  /** The line for [ms]: the last one that has started. -1 before the first. */
  function lineAt(ms) {
    const lines = shown.lyrics.lines;
    let lo = 0, hi = lines.length - 1, ans = -1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if ((lines[mid].t ?? 0) <= ms + LEAD_MS) { ans = mid; lo = mid + 1; } else hi = mid - 1;
    }
    return ans;
  }

  function tick(ms, jump = false) {
    if (!npOpen || !synced()) return;
    ms += offset();
    const i = lineAt(ms);
    if (i !== active) switchLine(i, jump);
    // Between lines, where the provider says when a line ends: a note under the cover.
    const ln = i >= 0 ? shown.lyrics.lines[i] : null;
    const gap = ln?.e != null && ms > ln.e + 800;
    if (gap !== inGap) {
      inGap = gap;
      np.lyricLine.replaceChildren(gap ? el('span', '♪') : coverLine(i));
    }
    sweep(ms);
    coverSweep(ms);
  }

  // The cover line's held letters, each with its word's end (for the glow); [] when none.
  let coverHeld = [];

  /**
   * The line under the cover: its text, or a note when there is none. Word-timed lines keep their
   * words, so held notes can crest and glow there too (lead vocals only, as in Limusic).
   */
  function coverLine(i) {
    coverHeld = [];
    const ln = i >= 0 ? shown.lyrics.lines[i] : null;
    const text = ln ? (ln.text || '').trim() : '';
    if (!text || text === '♪') return el('span', '♪');
    const words = (ln.w || []).filter((w) => !w[3]);
    // Short enough for two lines: the line isn't clipped then, so the glow and crest aren't cut off.
    if (text.length > 80 || !words.length || !words.some(([s, e, t]) => heldLetters(s, e, t))) return el('span', text);
    // Some providers time syllables, not words ("beau", "ti", "ful "): the pieces of one word, up
    // to the one that ends in a space. A held piece is a box of its own, and a line may break
    // beside a box even in the middle of a word, so a word with one in it is kept together (.nb).
    const kids = [];
    let word = [], wordHeld = false;
    const endWord = (space) => {
      if (word.length) kids.push(wordHeld && word.length > 1 ? el('span.nb', word) : word);
      if (space) kids.push(space);
      word = [];
      wordHeld = false;
    };
    for (const [s, e, t] of words) {
      const text = String(t);
      const body = text.trimEnd();
      const held = heldLetters(s, e, text);
      if (held) {
        const box = heldWordNodes(held, body)[0];
        for (const n of box.children) coverHeld.push({ n, e });
        word.push(box);
        wordHeld = true;
      } else if (body) word.push(body);
      if (body.length < text.length) endWord(text.slice(body.length));
    }
    endWord('');
    return el('span.has-held', kids);
  }

  function coverSweep(ms) {
    if (open || !coverHeld.length || !viz.fx.smooth) return;
    const t = ms + LEAD_MS / 2;
    for (const { n, e } of coverHeld) heldTick([n], e, t);
  }

  function switchLine(i, jump) {
    nodes[active]?.classList.remove('on');
    for (const w of wordNodes[active] || []) {
      w.classList.remove('sung', 'now');
      w.style.removeProperty('--p');
      // Held letters: their glow fades out (the transition) as the line is left behind.
      for (const lt of w.querySelectorAll('.lt')) lt.classList.remove('sung', 'lit');
    }
    active = i;
    inGap = false;
    wordState = (wordNodes[i] || []).map(() => -1);
    const node = nodes[i];
    node?.classList.add('on');
    // The cover line: the words being sung, or a note between them.
    np.lyricLine.replaceChildren(coverLine(i));
    if (open && node && performance.now() - userScrolledAt > 4000) {
      // Smooth on devices that keep up; a jump where the visualiser had to cut back.
      np.lyrics.scrollTo({
        top: node.offsetTop - np.lyrics.clientHeight * 0.38,
        behavior: jump || !viz.fx.smooth ? 'auto' : 'smooth',
      });
    }
  }

  /**
   * The active line's words: sung ones lit, the one being sung lit up to where the singer is (a
   * soft edge sweeping across it), the rest dim. Only a word whose state changed is touched, and
   * only the one being sung every frame. Where the visualiser had to cut back, words light whole.
   */
  function sweep(ms) {
    const words = open ? wordNodes[active] : null;
    if (!words) return;
    const whole = !viz.fx.smooth;
    const t = ms + LEAD_MS / 2;
    for (let j = 0; j < words.length; j++) {
      const w = words[j];
      const s = +w.dataset.s, e = +w.dataset.e;
      const st = t >= e || (whole && t >= s) ? 2 : t >= s ? 1 : 0;
      if (st !== wordState[j]) {
        wordState[j] = st;
        w.classList.toggle('sung', st === 2);
        w.classList.toggle('now', st === 1);
        if (st !== 1) w.style.removeProperty('--p');
      }
      if (st === 1 && !w.classList.contains('held')) {
        w.style.setProperty('--p', `${(((t - s) / Math.max(1, e - s)) * 100).toFixed(1)}%`);
      }
      // Held notes light letter by letter, crest and glow (not where effects were cut back: there
      // they light whole, like every other word).
      if (!whole && w.classList.contains('held') && st > 0 && t < e + HELD_GLOW_AFTER_MS + 50) {
        heldTick(w.querySelectorAll('.lt'), e, t);
      }
    }
  }

  function toggle(force) {
    open = force ?? !open;
    $('#np').classList.toggle('lyrics-open', open);
    $('#np .ly-toggle')?.classList.toggle('on', open);
    if (open && synced()) { active = -2; tick(positionNow(), true); }
  }

  /** The TV's settings changed (maybe from another device): a new timing counts at once. */
  function settingsChanged() {
    if (synced()) tick(positionNow());
  }

  // Reading ahead or back holds the auto-scroll off for a few seconds.
  const held = () => { userScrolledAt = performance.now(); };

  return {
    load,
    tick,
    /** Opened or closed by hand (the Lyrics button, the cover line, Back): no more picking. */
    toggle(force) { auto = false; toggle(force); },
    settingsChanged,
    get isOpen() { return open; },
    restore() {
      for (const t of ['wheel', 'touchstart', 'pointerdown']) np.lyrics.addEventListener(t, held, { passive: true });
    },
    /** The full screen opens: lyrics if this song has them, else the cover (see choose). */
    enter() {
      auto = true;
      choose();
    },
  };
})();

/**
 * The visualiser: the TV analyses the audio it plays (see Spectrum on the app side) and streams
 * the frequency bands of what is being heard from /api/spectrum as Server-Sent Events, ~40 a
 * second. The spectrum rises along the bottom, mirrored from the middle (bass) outwards (treble),
 * in the chosen style (BAR_STYLES); the beat makes the cover pulse and glow.
 */
const viz = (() => {
  const BANDS = 48;
  const target = new Float32Array(BANDS);
  const shown = new Float32Array(BANDS);
  // Waves: two slower followers of `shown`, for the layers behind. Peaks: where each cap is.
  const slow1 = new Float32Array(BANDS);
  const slow2 = new Float32Array(BANDS);
  const peak = new Float32Array(BANDS);
  // A curve's points across the screen: the treble edge, the bands mirrored, the other edge.
  const xs = new Float32Array(BANDS * 2 + 2);
  const ys = new Float32Array(BANDS * 2 + 2);
  let style = 'bars';
  const barStyle = () => {
    const s = (TV ? tvSettings().tvBarStyle : localStorage.getItem(BAR_STYLE_KEY)) || 'bars';
    return BAR_STYLES.some(([k]) => k === s) ? s : 'bars';
  };
  let running = false, raf = 0, w = 0, h = 0, scale = 1;
  // The kick drum (see kickFollow): its level smoothed, its recent average, and an envelope per
  // effect: `beat` for the cover pulse, `flash` for the background, `glow` softer for the glow.
  let kickLevel = 0, kickAvg = 0, beat = 0, flash = 0, glow = 0, lastT = 0;
  let feed = null;
  let artRect = null, artRectAt = 0;
  let frameNo = 0;

  // --- which effects run ---------------------------------------------------------------------
  // Each effect can be switched on or off (Settings → Custom). In Auto, the governor turns them
  // off, most expensive first, until the screen keeps up with at least 30 fps; the level reached
  // is remembered on this device, so a slow TV box starts where it settled last time:
  //   1: background drift and floating cover off (big composited layers moving every frame)
  //   2: glow, background beat and smooth lyrics off, coarser canvas
  //   3: cover pulse off, bars redrawn at half rate
  //   4: bars off: the visualiser stops (track changes still cross-fade)
  const MIN_FPS = 30;
  const MAX_LEVEL = 4;
  // Versioned: bump it when rendering gets cheaper, so devices measure again from the top.
  const LEVEL_KEY = 'jt.fxLevel.2';
  let autoLevel = Math.min(MAX_LEVEL, +localStorage.getItem(LEVEL_KEY) || 0);
  // Each effect's strength: 0 off, 1 as designed, up to 2 (200 %, overdrive).
  const on = (yes) => (yes ? 1 : 0);
  const levelFx = (l) => ({
    drift: on(l < 1), float: on(l < 1), beat: on(l < 2), glow: on(l < 2), smooth: on(l < 2),
    pulse: on(l < 3), bars: on(l < 4), halfRate: l >= 3, coarse: l >= 2,
  });
  // Earlier versions' fixed levels, still accepted as settings.
  const LEGACY = { high: 0, medium: 1, low: 3, off: 4 };
  // (`TV` and the settings are declared further down: only call these after load.)
  const mode = () => (TV ? tvSettings().tvEffects : localStorage.getItem(FX_MODE_KEY)) || 'auto';
  function customFx() {
    if (LEGACY[mode()] != null) return levelFx(LEGACY[mode()]);
    const chosen = TV ? tvSettings().tvFx : readJson(FX_CUSTOM_KEY);
    const fx = levelFx(0); // anything not set is at 100 %
    for (const [k] of EFFECTS) fx[k] = strength(chosen?.[k]);
    return fx;
  }
  const effective = () => (mode() === 'auto' ? levelFx(autoLevel) : customFx());
  let fx = levelFx(autoLevel);
  const audioReactive = () => fx.bars > 0 || fx.glow > 0 || fx.pulse > 0 || fx.beat > 0;
  let winStart = 0, winFrames = 0, settleUntil = 0, reported = false, strikes = 0;

  /** The TV's "Measure again" (pressed on any device) arrives as a newer fxResetAt. */
  function checkReset() {
    if (!TV) return;
    const at = tvSettings().fxResetAt || 0;
    if (at <= (+localStorage.getItem('jt.fxResetSeen') || 0)) return;
    localStorage.setItem('jt.fxResetSeen', String(at));
    autoLevel = 0;
    localStorage.removeItem(LEVEL_KEY);
    console.log('visualiser: measuring again (Settings)');
  }

  function applyFx() {
    const box = $('#np');
    for (const k of ['drift', 'float', 'beat', 'pulse']) box.classList.toggle(`no-${k}`, !(fx[k] > 0));
    box.classList.toggle('no-viz', !(fx.bars > 0) && !(fx.glow > 0));
    // The CSS animations: the drift's speed (its reach is fixed, as far as the backdrop allows),
    // the floating cover's reach (see np-drift, np-float).
    box.style.setProperty('--drift', String(fx.drift));
    box.style.setProperty('--float', String(fx.float));
    box.style.setProperty('--lyric-feather', `${(0.3 * fx.smooth).toFixed(2)}em`);
    if (!(fx.beat > 0)) np.bg.style.removeProperty('--beat');
    if (!(fx.pulse > 0)) np.art.style.removeProperty('--pulse');
    np.viz.getContext('2d').clearRect(0, 0, np.viz.width, np.viz.height);
    // Nothing reacts to the music: no need for the TV to stream its spectrum.
    if (!audioReactive()) disconnect();
    else if (running && !document.hidden) connect();
    resize();
  }

  /** Which effects are off, in words, for Settings. */
  function offText(f) {
    const off = EFFECTS.filter(([k]) => !(f[k] > 0)).map(([, title]) => title.toLowerCase());
    return off.length ? `off: ${off.join(', ')}` : 'everything on';
  }

  /** Called each frame with rAF's timestamp; true when the visualiser should keep drawing. */
  function measure(t) {
    if (document.hidden || t < settleUntil) { winStart = 0; return; }
    if (!winStart) { winStart = t; winFrames = 0; return; }
    winFrames++;
    const span = t - winStart;
    if (span < 1500) return;
    const fps = (winFrames * 1000) / span;
    winStart = 0;
    if (!reported) {
      reported = true;
      console.log(`visualiser: ${fps.toFixed(1)} fps (${mode()}, ${offText(fx)})`);
    }
    if (mode() !== 'auto') return; // effects picked by hand stay
    // Two slow windows in a row: one can be a hiccup (garbage collection, a cover decoding).
    strikes = fps < MIN_FPS ? strikes + 1 : 0;
    if (strikes < 2 || autoLevel >= MAX_LEVEL) return;
    strikes = 0;
    autoLevel++;
    fx = levelFx(autoLevel);
    reported = false;
    localStorage.setItem(LEVEL_KEY, String(autoLevel));
    console.log(`visualiser: ${fps.toFixed(1)} fps, below ${MIN_FPS}; effects level ${autoLevel}`);
    applyFx();
    settleUntil = t + 1000; // let the change take effect before measuring again
  }

  function connect() {
    if (feed) return;
    feed = new EventSource('/api/spectrum');
    feed.onmessage = (e) => {
      const bytes = atob(e.data);
      for (let i = 0; i < BANDS; i++) target[i] = i < bytes.length ? bytes.charCodeAt(i) / 255 : 0;
    };
    // EventSource reconnects by itself; meanwhile let the bars fall.
    feed.onerror = () => target.fill(0);
  }

  function disconnect() {
    feed?.close();
    feed = null;
    target.fill(0);
  }

  // A hidden page needn't hold a stream open on the TV.
  document.addEventListener('visibilitychange', () => {
    if (!running) return;
    if (document.hidden) disconnect(); else if (audioReactive()) connect();
  });

  function resize() {
    const box = $('#np');
    // Below full resolution: bars don't need it, and the TV box's GPU will thank us.
    scale = TV ? (fx.coarse ? 0.33 : 0.5) : Math.min(window.devicePixelRatio || 1, fx.coarse ? 1 : 1.5);
    w = Math.max(1, Math.round(box.clientWidth * scale));
    h = Math.max(1, Math.round(box.clientHeight * scale));
    if (np.viz.width !== w || np.viz.height !== h) { np.viz.width = w; np.viz.height = h; }
    artRect = null;
  }

  /** Where the cover sits on the canvas; re-measured now and then rather than every frame. */
  function coverRect(t) {
    if (!artRect || t - artRectAt > 1000) {
      const art = np.art.getBoundingClientRect();
      const box = $('#np').getBoundingClientRect();
      artRect = { cx: art.left - box.left + art.width / 2, cy: art.top - box.top + art.height / 2, size: art.width };
      artRectAt = t;
    }
    return artRect;
  }

  function draw(t) {
    if (!running) return;
    raf = requestAnimationFrame(draw);
    measure(t);
    if (!audioReactive()) return;
    // Where Auto had to cut back far, the bars are redrawn every other frame.
    if (fx.halfRate && (++frameNo & 1)) return;
    const g = np.viz.getContext('2d');
    if (!state?.playing) target.fill(0);
    // Fast attack, slow release: punchy, without flicker.
    for (let i = 0; i < BANDS; i++) {
      const d = target[i] - shown[i];
      shown[i] += d * (d > 0 ? 0.55 : 0.12);
    }
    kickFollow(t);
    const [r, gg, b] = np.accent;
    if (fx.bars > 0 || fx.glow > 0) g.clearRect(0, 0, w, h);

    // Glow behind the cover, breathing with the bass.
    const art = fx.glow > 0 ? coverRect(t) : null;
    if (art?.size) {
      const cx = art.cx * scale;
      const cy = art.cy * scale;
      const rad = art.size * scale * (0.62 + glow * 0.45 * fx.glow);
      const halo = g.createRadialGradient(cx, cy, rad * 0.25, cx, cy, rad);
      halo.addColorStop(0, `rgba(${r},${gg},${b},${Math.min(1, (0.18 + glow * 0.42) * fx.glow).toFixed(3)})`);
      halo.addColorStop(1, `rgba(${r},${gg},${b},0)`);
      g.fillStyle = halo;
      g.fillRect(cx - rad, cy - rad, rad * 2, rad * 2);
    }

    if (fx.bars > 0) drawSpectrum(g, r, gg, b);

    if (fx.pulse > 0) np.art.style.setProperty('--pulse', (1 + beat * 0.045 * fx.pulse).toFixed(4));
    // Stronger flashes: a darker rest and a brighter beat.
    if (fx.beat > 0) np.bg.style.setProperty('--beat', Math.min(1, 0.8 - 0.12 * (fx.beat - 1) + flash * 0.35 * fx.beat).toFixed(3));
  }

  // The kick drum's bands: the lowest bands are single FFT bins ~22 Hz apart (Spectrum on the app
  // side: 2048 points at 44.1 or 48 kHz), so 1–3 are about 45–95 Hz, a kick's body. Band 0 is
  // sub-bass rumble; above ~100 Hz the bass guitar and low toms would make it twitch.
  const KICK_BANDS = [1, 2, 3];
  const KICK_WEIGHTS = [0.3, 0.4, 0.3];
  /** Exponential smoothing with time constant [tau] seconds over [dt] seconds. */
  const ease = (from, to, tau, dt) => from + (to - from) * (1 - Math.exp(-dt / tau));

  /**
   * Follows kick-drum hits for the glow, the cover pulse and the background: how far the kick
   * band's energy jumps above its own recent average (so a steady bassline doesn't count), past a
   * small threshold (so little wobbles don't either). Rises quickly, decays slowly (the pulse
   * 0.3 s, the background 0.4 s, the glow 0.6 s); in seconds, so the same at any frame rate.
   */
  function kickFollow(t) {
    const dt = lastT ? Math.min(0.1, (t - lastT) / 1000) : 1 / 60;
    lastT = t;
    let e = 0;
    for (let i = 0; i < KICK_BANDS.length; i++) e += target[KICK_BANDS[i]] * KICK_WEIGHTS[i];
    kickLevel = ease(kickLevel, e, 0.012, dt); // takes the edge off the ~40 Hz feed's steps
    kickAvg = ease(kickAvg, kickLevel, 1.5, dt);
    const hit = Math.min(1, Math.max(0, (kickLevel - kickAvg - 0.035) * 5));
    beat = ease(beat, hit, hit > beat ? 0.03 : 0.3, dt); // cover pulse
    flash = ease(flash, hit, hit > flash ? 0.03 : 0.4, dt); // background
    glow = ease(glow, hit, hit > glow ? 0.06 : 0.6, dt);
  }

  /**
   * The spectrum along the bottom, mirrored around the middle, in the chosen style. Strength
   * (fx.bars): how tall (up to 60 % of the screen in overdrive) and how vivid.
   */
  function drawSpectrum(g, r, gg, b) {
    const slot = w / (BANDS * 2);
    const maxH = h * 0.3 * fx.bars;
    const vivid = Math.min(1, 0.75 * Math.sqrt(fx.bars));
    const height = (v) => Math.pow(v, 2.2) * maxH;
    const rgba = (a, k = 0) => {
      // k: 0 the accent, towards 1 lighter (the front layer stands out from those behind).
      const mix = (c) => Math.round(c + (255 - c) * k);
      return `rgba(${mix(r)},${mix(gg)},${mix(b)},${Math.max(0, Math.min(1, a)).toFixed(3)})`;
    };
    // Vertical: strong at the bottom, fading out towards the top of the tallest reach.
    const fade = (bottom, top, k = 0) => {
      const f = g.createLinearGradient(0, h, 0, h - Math.max(1, maxH * 1.15));
      f.addColorStop(0, rgba(bottom, k));
      f.addColorStop(1, rgba(top, k));
      return f;
    };

    if (style === 'curve' || style === 'waves') {
      if (style === 'waves') {
        // Behind: two slower, taller, fainter layers; each trails the one in front.
        for (let i = 0; i < BANDS; i++) {
          slow1[i] += (shown[i] - slow1[i]) * 0.09;
          slow2[i] += (shown[i] - slow2[i]) * 0.04;
        }
        curve(g, slow2, height, 1.25, fade(0.32 * vivid, 0.02), null);
        curve(g, slow1, height, 1.1, fade(0.45 * vivid, 0.03, 0.15), null);
      }
      curve(g, shown, height, 1, fade(0.7 * vivid, 0.06, style === 'waves' ? 0.3 : 0),
        rgba(Math.min(1, 0.95 * vivid + 0.1), 0.35));
      return;
    }

    // Bars (and bars with peak caps), from the middle out.
    const bw = Math.max(1, slot * (style === 'peaks' ? 0.5 : 0.62));
    g.fillStyle = fade(vivid, 0.05);
    for (let i = 0; i < BANDS; i++) {
      const v = shown[i];
      if (v < 0.01) continue;
      const bh = height(v);
      const off = (i + 0.5) * slot - bw / 2;
      g.fillRect(w / 2 + off, h - bh, bw, bh);
      g.fillRect(w / 2 - off - bw, h - bh, bw, bh);
    }
    if (style !== 'peaks') return;
    // Caps: jump up with a peak, then float down slowly.
    const capH = Math.max(1, 3 * scale);
    g.fillStyle = rgba(Math.min(1, vivid + 0.15), 0.4);
    for (let i = 0; i < BANDS; i++) {
      peak[i] = Math.max(shown[i], peak[i] - 0.006);
      if (peak[i] < 0.02) continue;
      const y = h - height(peak[i]) - capH * 2;
      const off = (i + 0.5) * slot - bw / 2;
      g.fillRect(w / 2 + off, y, bw, capH);
      g.fillRect(w / 2 - off - bw, y, bw, capH);
    }
  }

  /**
   * One filled curve through the bands (mirrored around the middle, out to both edges), its top
   * smoothed with quadratic curves through the midpoints; [line]: a stroke along the top.
   */
  function curve(g, vals, height, mult, fill, line) {
    const slot = w / (BANDS * 2);
    const last = xs.length - 1;
    xs[0] = 0;
    ys[0] = h - height(vals[BANDS - 1]) * mult;
    for (let i = 0; i < BANDS; i++) {
      const y = h - height(vals[i]) * mult;
      xs[BANDS - i] = w / 2 - (i + 0.5) * slot; ys[BANDS - i] = y; // left, treble at the edge
      xs[BANDS + 1 + i] = w / 2 + (i + 0.5) * slot; ys[BANDS + 1 + i] = y; // right
    }
    xs[last] = w;
    ys[last] = ys[0];
    const top = () => {
      g.moveTo(xs[0], ys[0]);
      for (let i = 1; i < last; i++) {
        g.quadraticCurveTo(xs[i], ys[i], (xs[i] + xs[i + 1]) / 2, (ys[i] + ys[i + 1]) / 2);
      }
      g.lineTo(xs[last], ys[last]);
    };
    // The area first, then the edge over it, so the fill doesn't cover half the line.
    g.beginPath();
    top();
    g.lineTo(w, h);
    g.lineTo(0, h);
    g.closePath();
    g.fillStyle = fill;
    g.fill();
    if (!line) return;
    g.beginPath();
    top();
    g.strokeStyle = line;
    g.lineWidth = Math.max(1, 2 * scale);
    g.lineJoin = 'round';
    g.stroke();
  }

  window.addEventListener('resize', () => { if (running) resize(); });

  return {
    start() {
      if (running) return;
      running = true;
      checkReset();
      style = barStyle();
      fx = effective();
      applyFx();
      // The cover's entrance animation and first layout aren't representative: measure after.
      winStart = 0;
      reported = false;
      settleUntil = performance.now() + 1500;
      raf = requestAnimationFrame(draw);
    },
    /** Don't judge frame times while a one-off transition (a track change) runs. */
    settle(ms) {
      settleUntil = Math.max(settleUntil, performance.now() + ms);
      winStart = 0;
    },
    /** The effects in use (for the lyrics: `smooth`). */
    get fx() { return fx; },
    /** What an earlier version's fixed level (`high` … `off`) meant, effect by effect. */
    presetFx: (name) => levelFx(LEGACY[name] ?? 0),
    /** Start over with every effect (Settings → Measure again). */
    reset() {
      autoLevel = 0;
      localStorage.removeItem(LEVEL_KEY);
      fx = effective();
      if (running) applyFx();
    },
    /** Settings changed (here, or the TV's from another device): use the effects they ask for. */
    refresh() {
      checkReset();
      style = barStyle();
      const want = effective();
      if (JSON.stringify(want) === JSON.stringify(fx)) return;
      fx = want;
      reported = false;
      if (running) applyFx();
    },
    /** What Auto settled on, for Settings. [ofTv]: from another device, which can't know. */
    levelText(ofTv) {
      if (ofTv && !TV) return `Auto remembers how much ${PLAYER} can show smoothly. This makes it work that out again.`;
      return `Auto settled on: ${offText(levelFx(autoLevel))}. This starts again with everything and measures.`;
    },
    stop() {
      running = false;
      cancelAnimationFrame(raf);
      disconnect();
      kickLevel = kickAvg = beat = flash = glow = lastT = 0;
      shown.fill(0);
      slow1.fill(0);
      slow2.fill(0);
      peak.fill(0);
    },
  };
})();

/* ================================================================ notification controls */

// Phones and computers show media controls (the notification shade, the lock screen, a watch,
// headset buttons) for a page that plays audio and describes it with a Media Session. The music
// plays on the TV, so this page plays a loop of near-silence to qualify, mirrors the TV's track,
// artwork, position and play state into the Media Session, and sends the buttons to the TV.
// Not on the TV itself: there the app's own MediaSession does this.

const phoneControls = (() => {
  // (`TV` is declared further down; this runs at load.)
  const params = new URLSearchParams(location.search);
  // The TV, and the app's own page on a phone (`?app=1`), have the app's real media notification.
  const supported = !params.has('tv') && !params.has('app') && 'mediaSession' in navigator && typeof MediaMetadata === 'function';
  const KEY = 'jt.notificationControls';
  let enabled = supported && localStorage.getItem(KEY) !== 'off';
  let audio = null, unlocked = false, shownTrack = '', positionAt = 0;
  const ms = supported ? navigator.mediaSession : null;

  /**
   * Ten seconds of a 30 Hz hum at about −66 dBFS (RMS). Inaudible (hearing needs ~60 dB SPL that
   * low, and phone speakers can't make it at all), but over Chrome's silence threshold (−72 dBFS,
   * its AudioPowerMonitor). A tab Chrome thinks is silent may be frozen in the background, and
   * then the notification's buttons have to bring the browser up to run, closing the shade. 300
   * whole cycles, so the loop is seamless.
   */
  function silence() {
    const rate = 8000, n = rate * 10, hz = 30, amplitude = 24; // RMS 17 / 32768 ≈ −65.7 dBFS
    const buf = new ArrayBuffer(44 + n * 2), v = new DataView(buf);
    const str = (o, s) => { for (let i = 0; i < s.length; i++) v.setUint8(o + i, s.charCodeAt(i)); };
    str(0, 'RIFF'); v.setUint32(4, 36 + n * 2, true); str(8, 'WAVE');
    str(12, 'fmt '); v.setUint32(16, 16, true); v.setUint16(20, 1, true); v.setUint16(22, 1, true);
    v.setUint32(24, rate, true); v.setUint32(28, rate * 2, true); v.setUint16(32, 2, true); v.setUint16(34, 16, true);
    str(36, 'data'); v.setUint32(40, n * 2, true);
    for (let i = 0; i < n; i++) v.setInt16(44 + i * 2, Math.round(amplitude * Math.sin((2 * Math.PI * hz * i) / rate)), true);
    return URL.createObjectURL(new Blob([buf], { type: 'audio/wav' }));
  }

  // Browsers only start audio after a tap or key press on the page; the first one anywhere will do.
  function unlock() {
    if (!enabled || unlocked) return;
    if (!audio) {
      audio = new Audio(silence());
      audio.loop = true;
    }
    audio.play().then(() => { unlocked = true; shownTrack = ''; sync(); }).catch(() => {});
  }

  function artwork(url) {
    if (!url) return [];
    return [192, 512].map((px) => ({ src: new URL(thumb(url, px), location.href).href, sizes: `${px}x${px}` }));
  }

  function sync() {
    if (!enabled || !unlocked) return;
    const s = state, c = s?.current;
    if (!c) {
      audio.pause();
      ms.metadata = null;
      ms.playbackState = 'none';
      shownTrack = '';
      return;
    }
    if (c.videoId !== shownTrack) {
      shownTrack = c.videoId;
      ms.metadata = new MediaMetadata({ title: c.title, artist: c.artists || '', album: c.album || '', artwork: artwork(c.thumbnail) });
    }
    if (s.playing && audio.paused) audio.play().catch(() => {});
    if (!s.playing && !audio.paused) audio.pause();
    ms.playbackState = s.playing ? 'playing' : 'paused';
    // The notification's progress bar runs on by itself; correct it now and then.
    if (ms.setPositionState && s.durationMs > 0 && Date.now() - positionAt > 2000) {
      positionAt = Date.now();
      try {
        ms.setPositionState({ duration: s.durationMs / 1000, position: Math.min(s.positionMs, s.durationMs) / 1000, playbackRate: s.playing ? 1 : 0 });
      } catch { /* an older browser */ }
    }
  }

  if (supported) {
    const on = (action, fn) => { try { ms.setActionHandler(action, fn); } catch { /* not supported here */ } };
    on('play', () => cmd.play());
    on('pause', () => cmd.pause());
    on('stop', () => cmd.pause());
    on('nexttrack', () => cmd.next());
    on('previoustrack', () => cmd.prev());
    on('seekto', (d) => { positionAt = 0; cmd.seek(d.seekTime * 1000); });
    on('seekbackward', (d) => cmd.seek(Math.max(0, positionNow() - (d.seekOffset || 10) * 1000)));
    on('seekforward', (d) => cmd.seek(positionNow() + (d.seekOffset || 10) * 1000));
    for (const t of ['pointerdown', 'keydown']) window.addEventListener(t, unlock, { capture: true, passive: true });
  }

  return {
    supported,
    get enabled() { return enabled; },
    setEnabled(v) {
      enabled = v;
      localStorage.setItem(KEY, v ? 'on' : 'off');
      if (v) {
        unlock();
        toast('Controls will show in this device’s notifications');
      } else {
        audio?.pause();
        unlocked = false;
        if (ms) { ms.metadata = null; ms.playbackState = 'none'; }
        toast('Notification controls off');
      }
    },
    sync,
  };
})();

/**
 * One volume step on the player this page controls, with a short "Volume 45 %" note. Used by
 * keyboards' volume keys, and by the app: showing another player's page, it hands the phone's (or
 * the TV remote's) volume buttons to this function instead of the device's own volume.
 */
let volumeNote = null;
let volumeNoteTimer = 0;
window.remoteVolume = (step) => {
  if (!state) return false;
  const v = Math.max(0, Math.min(100, (state.volume ?? 50) + step));
  state.volume = v;
  cmd.volume(v);
  barParts?.vol.sync();
  npParts?.vol.sync();
  // One note, updated while the button is held, rather than a toast per step.
  if (!volumeNote || !volumeNote.isConnected) {
    volumeNote = el('div.toast');
    $('#toasts').appendChild(volumeNote);
  }
  volumeNote.replaceChildren(icon(v === 0 ? 'volumeOff' : 'volume', 'sm'), ` Volume ${v} %`);
  clearTimeout(volumeNoteTimer);
  volumeNoteTimer = setTimeout(() => { volumeNote?.remove(); volumeNote = null; }, 1500);
  return true;
};

// Keyboards with volume keys (and some remotes paired with a computer) turn the player's volume.
// Phones don't hand their side buttons to web pages; the app passes them on itself (above).
window.addEventListener('keydown', (e) => {
  if (TV || !state) return;
  const step = { AudioVolumeUp: 5, VolumeUp: 5, AudioVolumeDown: -5, VolumeDown: -5 }[e.key];
  if (!step) return;
  e.preventDefault();
  remoteVolume(step);
});

/* ================================================================ queue */

function toggleQueue() {
  queueOpen = !queueOpen;
  $('#queue').hidden = !queueOpen;
  // In landscape the full-screen player makes room for the queue beside it (app.css).
  document.body.classList.toggle('queue-open', queueOpen);
  lastQueueKey = '';
  lastNowKey = '';
  if (queueOpen) renderQueue();
  renderBar();
  if (npOpen) {
    npKey = ''; // its Queue button shows whether the queue is open
    renderNowPlaying();
    window.dispatchEvent(new Event('resize')); // the visualiser's canvas follows the player's new width
  }
}

/** A song being dragged in the queue: redrawing the list under the finger would drop it. */
let queueDragging = false;

/**
 * Dragging an upcoming song by its handle to another place in the queue, by touch or mouse. The row
 * follows the pointer; the row it is over is marked where it will land; the list scrolls when the
 * pointer nears its top or bottom. Let go: the song moves to that row's place (queue/move).
 */
function dragQueueItem(e, row, from) {
  if (e.button > 0) return;
  e.preventDefault();
  e.stopPropagation();
  const handle = e.currentTarget;
  const body = row.closest('.q-body');
  const rows = $$('.q-item.movable', body);
  const startY = e.clientY;
  const startScroll = body.scrollTop;
  let y = e.clientY;
  let target = null;
  queueDragging = true;
  row.classList.add('dragging');
  handle.setPointerCapture(e.pointerId);
  const mark = () => {
    row.style.transform = `translateY(${y - startY + body.scrollTop - startScroll}px)`;
    target = null;
    for (const r of rows) {
      r.classList.remove('drop-before', 'drop-after');
      if (r === row || target) continue;
      const b = r.getBoundingClientRect();
      if (y >= b.top && y < b.bottom) target = r;
    }
    if (target) target.classList.add(+target.dataset.index > from ? 'drop-after' : 'drop-before');
  };
  const scroller = setInterval(() => {
    const b = body.getBoundingClientRect();
    const v = y < b.top + 48 ? -10 : y > b.bottom - 48 ? 10 : 0;
    if (v) { body.scrollTop += v; mark(); }
  }, 16);
  const move = (ev) => { y = ev.clientY; mark(); };
  const end = (ev) => {
    clearInterval(scroller);
    handle.removeEventListener('pointermove', move);
    handle.removeEventListener('pointerup', end);
    handle.removeEventListener('pointercancel', end);
    const to = ev.type === 'pointerup' && target ? +target.dataset.index : null;
    row.classList.remove('dragging');
    row.style.transform = '';
    for (const r of rows) r.classList.remove('drop-before', 'drop-after');
    queueDragging = false;
    lastQueueKey = '';
    if (to != null && to !== from) cmd.move(from, to).catch(() => renderQueue());
    else renderQueue();
  };
  handle.addEventListener('pointermove', move);
  handle.addEventListener('pointerup', end);
  handle.addEventListener('pointercancel', end);
}

function renderQueue() {
  const box = $('#queue');
  const s = state;
  if (!s || queueDragging) return;
  const key = JSON.stringify([s.version]);
  if (key === lastQueueKey) return;
  lastQueueKey = key;
  const list = s.queue || [];
  const curPos = list.findIndex((it) => it.index === s.index);
  const past = curPos > 0 ? list.slice(0, curPos) : [];
  const current = curPos >= 0 ? list[curPos] : null;
  const upcoming = curPos >= 0 ? list.slice(curPos + 1) : list;
  const queued = upcoming.filter((it) => !it.autoplay);
  const auto = upcoming.filter((it) => it.autoplay);
  const canMove = !s.shuffle;

  const item = (it, kind) => {
    // Upcoming songs, in play order (not while shuffling): draggable by their handle.
    const movable = canMove && kind === '';
    const row = itemRow(it, kind, movable);
    if (movable && !TV) {
      row.append(el('button.icon-btn.sm.q-drag', {
        type: 'button', title: 'Drag to move', 'aria-label': `Move ${it.title}`,
        onpointerdown: (e) => dragQueueItem(e, row, it.index),
        onclick: (e) => e.stopPropagation(),
        oncontextmenu: (e) => e.preventDefault(),
      }, icon('drag', 'sm')));
    }
    return row;
  };
  const itemRow = (it, kind, movable) => el('div.q-item', {
    class: kind + (movable ? ' movable' : ''),
    dataset: { index: it.index },
    tabindex: 0,
    onclick: () => cmd.jump(it.index),
    oncontextmenu: (e) => {
      e.preventDefault();
      openMenu({ x: e.clientX, y: e.clientY }, [
        kind !== 'current' && { label: 'Remove from queue', icon: 'close', action: () => cmd.remove(it.index) },
        canMove && kind !== 'past' && it.index > 0 && { label: 'Move up', icon: 'up', action: () => cmd.move(it.index, it.index - 1) },
        ...songMenu(it),
      ], it.title);
    },
  },
  img(it.thumbnail, 40),
  el('div.txt', el('div.t.ellipsis', it.title), el('div.a.ellipsis', it.artists)),
  kind !== 'current' && el('div.ops',
    canMove && it.index > 0 && kind !== 'past' && el('button.icon-btn.sm.q-move', { type: 'button', title: 'Move up', onclick: (e) => { e.stopPropagation(); cmd.move(it.index, it.index - 1); } }, icon('up', 'sm')),
    canMove && kind !== 'past' && el('button.icon-btn.sm.q-move', { type: 'button', title: 'Move down', onclick: (e) => { e.stopPropagation(); cmd.move(it.index, Math.min(it.index + 1, (s.queue.length || 1) - 1)); } }, icon('down', 'sm')),
    el('button.icon-btn.sm', { type: 'button', title: 'Remove', onclick: (e) => { e.stopPropagation(); cmd.remove(it.index); } }, icon('close', 'sm'))));

  const autoSwitch = el('span.switch', { class: s.autoplay ? 'on' : '', role: 'switch', 'aria-checked': !!s.autoplay, onclick: () => cmd.autoplay(!s.autoplay) }, 'Autoplay', el('span.knob'));
  box.replaceChildren(
    el('div.q-head',
      el('h2', 'Queue'),
      upcoming.length > 0 && el('button.icon-btn.sm', { type: 'button', title: 'Clear upcoming', onclick: cmd.clearUpcoming }, icon('clear', 'sm')),
      el('button.icon-btn.sm', { type: 'button', 'aria-label': 'Close queue', onclick: toggleQueue }, icon('close', 'sm'))),
    el('div.q-body',
      !list.length && el('div.q-empty', 'The queue is empty. Play something from Home or Search.'),
      past.length > 0 && el('details', el('summary.q-label', icon('history', 'sm'), `Played (${past.length})`), past.map((it) => item(it, 'past'))),
      current && [el('div.q-label', 'Now playing'), item(current, 'current')],
      el('div.q-label', el('span.grow', 'Next up'), autoSwitch),
      queued.map((it) => item(it, '')),
      !queued.length && !auto.length && el('div.q-empty', s.radioLoading ? 'Finding more music…' : s.autoplay ? 'Autoplay will keep the music going.' : 'Nothing queued.'),
      auto.length > 0 && [el('div.q-label', icon('infinity', 'sm'), 'Autoplay'), auto.map((it) => item(it, ''))],
      s.radioLoading && auto.length > 0 && el('div.q-empty', 'Finding more music…')));
}

/* ================================================================ account & sign-in */

// Sign-in opens Google's own sign-in page in a browser on the TV, so the session cookies land where
// they're used; this page shows a live picture of it and types into it (see the mirror below).
// Progress arrives through the normal state feed as `state.account`.

let account = { status: 'signedOut' };
let accountKey = '';
let accountKnown = false;
let signinOpen = false;

function renderAccount(a) {
  const prev = account.status;
  const first = !accountKnown;
  accountKnown = true;
  account = a;
  const key = JSON.stringify(a);
  if (key === accountKey) return;
  accountKey = key;
  if (first) {
    // The page rendered before the TV said who is signed in; only the library depends on it.
    if (a.status === 'signedIn' && /^#\/library/.test(location.hash)) route();
  } else if (prev !== a.status && (a.status === 'signedIn' || prev === 'signedIn')) {
    // Home, search and library answers depend on who is signed in.
    cache.clear();
    if (a.status === 'signedIn') toast(`Signed in${a.name ? ' as ' + a.name : ''}`);
    else if (a.error) toast(a.error, true);
    if (/^#?\/?$|^#\/library|^#\/settings/.test(location.hash || '#/')) route();
  }
  const box = $('#account');
  if (a.status === 'signedIn') {
    box.replaceChildren(el('button.acct', {
      type: 'button', title: 'Account',
      onclick: (e) => openMenu(e.currentTarget, [
        { label: 'Library', icon: 'library', action: () => go('#/library') },
        { label: 'Settings', icon: 'settings', action: () => go('#/settings') },
        { label: 'Sign out', icon: 'logout', action: signOut },
      ], a.email || a.name || 'Signed in'),
    },
    a.photo ? img(a.photo, 32) : el('span.ph', icon('artist', 'sm')),
    el('div.who.label', el('div.n.ellipsis', a.name || 'Signed in'), a.email && el('div.e.ellipsis', a.email))));
  } else {
    box.replaceChildren(el('button.btn.primary', { type: 'button', onclick: openSignIn, title: 'Sign in' },
      icon('artist', 'sm'), el('span.label', 'Sign in')));
  }
  if (signinOpen) renderSignIn();
}

function openSignIn() {
  signinOpen = true;
  // On the server's own device, its Google accounts can be offered first (Android's picker).
  if (!webLoginBusy()) apiPost('weblogin/start', { local: SERVED_HERE }).catch(() => {});
  renderSignIn();
}

function webLoginBusy() {
  const s = account.webLogin?.status;
  return s === 'active' || s === 'waiting_for_tv';
}

function closeSignIn(cancel) {
  signinOpen = false;
  mirrorKey = '';
  $('#modal').hidden = true;
  $('#modal').classList.remove('wide');
  if (cancel && webLoginBusy()) apiPost('weblogin/cancel').catch(() => {});
}

// --- browser sign-in mirror ---------------------------------------------------------------------
// The TV opens Google's sign-in page in its own browser, so the cookies land where they're used.
// This dialog shows a live picture of that page: tapping the picture taps the TV's page, and the
// text box types into whatever field is selected there.

let mirrorKey = '';
let mirrorLoop = 0;

async function pumpMirror(imgEl, loop) {
  let url = null;
  while (loop === mirrorLoop && imgEl.isConnected) {
    try {
      const r = await fetch('/api/weblogin/frame.jpg?t=' + Date.now(), { cache: 'no-store' });
      if (r.status === 200) {
        const next = URL.createObjectURL(await r.blob());
        imgEl.src = next;
        if (url) URL.revokeObjectURL(url);
        url = next;
        imgEl.parentElement?.classList.add('live');
      }
    } catch { /* the next round tries again */ }
    await new Promise((res) => setTimeout(res, 450));
  }
  if (url) URL.revokeObjectURL(url);
}

function mirrorBody() {
  const pic = el('img', { alt: `Google sign-in on ${PLAYER}`, draggable: false });
  pic.addEventListener('click', (e) => {
    const r = pic.getBoundingClientRect();
    if (!r.width || !r.height) return;
    apiPost('weblogin/tap', { x: (e.clientX - r.left) / r.width, y: (e.clientY - r.top) / r.height }).catch(() => {});
    // Show the tap where it landed, so a miss is obvious.
    const dot = el('span.tap-dot', { style: { left: `${e.clientX - r.left}px`, top: `${e.clientY - r.top}px` } });
    pic.parentElement.appendChild(dot);
    setTimeout(() => dot.remove(), 500);
  });
  const text = el('input', {
    type: 'text', placeholder: 'Type here, then Send', autocomplete: 'off', autocapitalize: 'off', spellcheck: false,
    'aria-label': `Text to type on ${PLAYER}`,
  });
  const hide = el('input', { type: 'checkbox' });
  const syncHide = () => { text.type = hide.checked ? 'password' : 'text'; };
  hide.addEventListener('change', syncHide);
  const send = async (enter) => {
    if (text.value) await apiPost('weblogin/text', { text: text.value }).catch(() => {});
    text.value = '';
    if (enter) apiPost('weblogin/key', { key: 'Enter' }).catch(() => {});
    text.focus();
  };
  text.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); send(true); } });
  const key = (k, label) => el('button.btn.sm', { type: 'button', onclick: () => apiPost('weblogin/key', { key: k }).catch(() => {}) }, label);
  const scroll = (dy, label) => el('button.btn.sm', { type: 'button', onclick: () => apiPost('weblogin/scroll', { dy }).catch(() => {}) }, label);
  const loop = ++mirrorLoop;
  setTimeout(() => pumpMirror(pic, loop), 0);
  return [
    el('h2', 'Sign in with Google'),
    el('p', `This is Google’s sign-in page, open on ${PLAYER}. Tap a field in the picture, then type below. Two-step prompts on your phone work as usual.`),
    el('div.mirror', pic, el('div.mirror-wait', el('span.spinner'), `Opening on ${PLAYER}…`)),
    el('div.mirror-input', text, el('button.btn.primary', { type: 'button', onclick: () => send(false) }, 'Send')),
    el('div.row-btns.mirror-keys',
      key('Enter', 'Enter ↵'), key('Backspace', '⌫'), key('Tab', 'Tab ⇥'),
      scroll(-400, 'Scroll ↑'), scroll(400, 'Scroll ↓'),
      el('label.hide-text', hide, 'Hide typing')),
    el('p', { style: { fontSize: '12px' } }, `Your password goes from this page to ${PLAYER_S} browser and on to Google; Lune keeps only the session cookies.`),
  ];
}

function renderSignIn() {
  const a = account;
  const m = $('#modal');
  if (a.status === 'signedIn' && !webLoginBusy()) return closeSignIn(false);
  const close = el('button.icon-btn.sm.x', { type: 'button', 'aria-label': 'Close', onclick: () => closeSignIn(true) }, icon('close', 'sm'));
  const web = a.webLogin || { status: 'idle' };
  // Keep the live picture (and what's typed) across state updates.
  const key = web.status + (web.error || '');
  if (key === mirrorKey && !m.hidden) return;
  mirrorKey = key;
  // On the device running the sign-in (the TV's screen, the app on a phone) Google's page is right
  // there over this one: no mirror picture of it, which also needs the app on screen to capture.
  m.classList.toggle('wide', web.status === 'active' && !SERVED_HERE);
  let body;
  if (web.status === 'active' && SERVED_HERE) {
    body = [el('h2', 'Sign in with Google'),
      el('div.waiting', el('span.spinner'), 'Google’s sign-in is open on this screen.'),
      el('p', 'If Google asks you to confirm on your phone, do that and come back: sign-in finishes here by itself.')];
  } else if (web.status === 'active') {
    body = mirrorBody();
  } else if (web.status === 'waiting_for_tv') {
    body = [el('h2', 'Sign in with Google'),
      el('div.waiting', el('span.spinner'), `Waiting for Lune to open on ${PLAYER}…`),
      el('p', `If nothing happens, open Lune on ${PLAYER}; sign-in continues there.`)];
  } else if (web.status === 'failed') {
    body = [el('h2', 'Sign in with Google'), el('p.err', web.error || 'Sign-in failed'),
      el('div.row-btns', el('button.btn.primary', { type: 'button', onclick: () => apiPost('weblogin/start', { local: SERVED_HERE }).catch(() => {}) }, 'Try again'))];
  } else {
    body = [el('h2', 'Sign in with Google'), el('div.waiting', el('span.spinner'), `Opening Google’s sign-in on ${PLAYER}…`)];
  }
  m.replaceChildren(el('div.dialog', { role: 'dialog', 'aria-modal': 'true', onclick: (e) => e.stopPropagation() }, close, body));
  m.onclick = () => closeSignIn(true);
  m.hidden = false;
}

async function signOut() {
  await apiPost('auth/signout');
  toast('Signed out');
}

async function pageLibrary(query) {
  if (account.status !== 'signedIn') {
    return el('div.signin-cta',
      el('h2', 'Your library'),
      el('p', SERVED_HERE
        ? 'Sign in with your Google account to see your playlists, saved albums and liked songs.'
        : 'Sign in with your Google account to see your playlists, saved albums and liked songs. Google’s sign-in opens on the player device, and you fill it in from here.'),
      el('button.btn.primary', { type: 'button', onclick: openSignIn }, icon('artist', 'sm'), 'Sign in'));
  }
  const kind = new URLSearchParams(query || '').get('kind') || 'playlists';
  const tabs = [['playlists', 'Playlists'], ['songs', 'Liked songs'], ['albums', 'Albums'], ['artists', 'Artists']];
  const root = el('div',
    el('h1.page-title', 'Library'),
    el('div.tabs', tabs.map(([k, label]) => el('a.chip', { class: k === kind ? 'active' : '', href: `#/library?kind=${k}` }, label))));
  let data;
  try {
    data = await apiGet('library?' + q({ kind }));
  } catch (e) {
    root.appendChild(el('div.error-state', el('h2', 'Couldn’t load your library'), el('div', e.message)));
    return root;
  }
  if (kind === 'songs') {
    const songs = data.items || [];
    const menu = (song, row) => [{
      label: 'Remove from Liked songs', icon: 'playlistRemove',
      action: async () => {
        await rateSong(song, 'INDIFFERENT');
        if (ratingOf(song) !== 'INDIFFERENT') return; // refused
        const next = row.nextElementSibling || row.previousElementSibling;
        row.remove();
        songs.splice(songs.indexOf(song), 1);
        if (TV && next) focusEl(next);
        cache.delete('library?kind=songs');
      },
    }];
    root.appendChild(songs.length ? trackList(songs, { onPlayIndex: (i) => cmd.playSongs(songs, i), menu })
      : el('div.error-state', 'No liked songs yet.'));
  } else {
    const items = data.items || [];
    if (kind === 'playlists') {
      root.appendChild(el('div.row-btns.lib-actions',
        el('button.btn', { type: 'button', onclick: openNewPlaylist }, icon('plus', 'sm'), 'New playlist')));
    }
    root.appendChild(items.length ? el('div.grid', items.map(card)) : el('div.error-state', 'Nothing here yet.'));
  }
  return root;
}

/* ================================================================ TV mode */

// The TV shows this same page in a WebView (`?tv=1`). A remote has arrows, OK and Back, so:
// arrows move focus to the nearest item in that direction, OK activates it, holding OK (or the
// Menu key) opens its menu, and Back (handled by the app via `tvBack`) closes what is open.
// Touch keeps working as on a phone.

const TV = new URLSearchParams(location.search).has('tv');
if (TV) document.documentElement.classList.add('tv');

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), [tabindex]:not([tabindex="-1"])';
// Cards, rows and queue items are one stop each: their inner buttons are reached through the
// item's menu (hold OK), or one press of Right would land on the card's own play button.
const COMPOUND = '.card, .track, .q-item, .dial';

function visible(n) {
  if (n.closest('[hidden]')) return false;
  if (n.checkVisibility && !n.checkVisibility({ visibilityProperty: true })) return false;
  const r = n.getBoundingClientRect();
  return r.width > 0 && r.height > 0;
}

/** Where focus may go right now: an open menu or dialog traps it; now playing covers the page. */
function focusScope() {
  if (!$('#menu').hidden) return [$('#menu')];
  if (!$('#modal').hidden) return [$('#modal')];
  // The queue beside the player (landscape): the remote reaches both.
  if (npOpen) return queueOpen ? [$('#np'), $('#queue')] : [$('#np')];
  return [document.body];
}

function candidates() {
  return focusScope().flatMap((root) => $$(FOCUSABLE, root)).filter((n) => {
    const outer = n.parentElement?.closest(COMPOUND);
    return !outer && visible(n);
  });
}

/** Which part of the screen a control is in, for the remote's Up/Down. */
function region(n) {
  return n.closest('#sidebar') ? 'side' : n.closest('#main') ? 'main' : 'other';
}

/** The nearest candidate in a direction: distance along it, plus misalignment across it. */
function nearest(from, dir) {
  const a = from.getBoundingClientRect();
  const acx = a.left + a.width / 2, acy = a.top + a.height / 2;
  let best = null, bestScore = Infinity;
  for (const n of candidates()) {
    if (n === from || n.contains(from) || from.contains(n)) continue;
    const b = n.getBoundingClientRect();
    const bcx = b.left + b.width / 2, bcy = b.top + b.height / 2;
    let along, across;
    if (dir === 'right' || dir === 'left') {
      if (dir === 'right' ? bcx <= acx + 1 : bcx >= acx - 1) continue;
      along = dir === 'right' ? Math.max(0, b.left - a.right) : Math.max(0, a.left - b.right);
      across = Math.max(0, b.top - a.bottom, a.top - b.bottom);
      // Left/Right stays on its line: at the end of a shelf it stops rather than jumping
      // diagonally into the next one. Crossing between the sidebar and the page is the exception.
      if (across > 0 && !!from.closest('#sidebar') === !!n.closest('#sidebar')) continue;
    } else {
      if (dir === 'down' ? bcy <= acy + 1 : bcy >= acy - 1) continue;
      along = dir === 'down' ? Math.max(0, b.top - a.bottom) : Math.max(0, a.top - b.bottom);
      across = Math.max(0, b.left - a.right, a.left - b.right);
      // Up/Down stays in its column: the page's rows and the sidebar's links never trade places,
      // however far apart a row's control and the next row's sit (Settings: a switch on the right,
      // the next row's choices on the left). Left/Right crosses between them; the player bar
      // below is reachable from both.
      const ra = region(from), rb = region(n);
      if (ra !== rb && ra !== 'other' && rb !== 'other') continue;
    }
    const score = along + across * 3 + Math.hypot(bcx - acx, bcy - acy) * 0.01;
    if (score < bestScore) { bestScore = score; best = n; }
  }
  return best;
}

function focusEl(n) {
  if (!n) return;
  n.focus({ preventScroll: true });
  // Settings is one long column: keep the chosen row in the middle of the screen, so what comes
  // next is always in view. Elsewhere (shelves, grids) scroll only as far as needed.
  const block = n.closest('.settings') ? 'center' : 'nearest';
  n.scrollIntoView({ block, inline: 'nearest', behavior: 'smooth' });
}

/** Put focus somewhere sensible: a page's main action, else its first item. */
function focusFirst(root) {
  const scope = root || (npOpen ? $('#np') : $('#page'));
  const all = candidates().filter((n) => scope.contains(n));
  const main = all.find((n) => n.matches('.btn.primary, .play-btn'));
  focusEl(main || all[0] || candidates()[0]);
}

function focusLost() {
  const a = document.activeElement;
  return !a || a === document.body || a === $('#main') || !document.body.contains(a) || !visible(a) ||
    !focusScope().some((root) => root.contains(a));
}

/*
 * Focus that falls out from under the remote: a button that disables itself while it works
 * (Check now, Save, Set up), or a control redrawn with new state. The browser parks it on the
 * page body, and the next arrow would start again from the top. It goes back instead: to the same
 * control once it can take focus again, to the control redrawn in its place (same data-k), or,
 * when the user moves on before that, to whatever is nearest where it was.
 */
let lastFocus = null;
let focusRescue = 0;

function recoverFocus(nearby = false) {
  const f = lastFocus;
  if (!f) return false;
  const all = candidates();
  let n = f.node.isConnected && !f.node.disabled && all.includes(f.node) ? f.node : null;
  if (!n && f.key) n = all.find((c) => c.dataset?.k === f.key && !c.disabled);
  if (!n && nearby) {
    const cx = f.rect.left + f.rect.width / 2, cy = f.rect.top + f.rect.height / 2;
    let best = Infinity;
    for (const c of all) {
      if (c.disabled || c.closest('#sidebar')) continue;
      const r = c.getBoundingClientRect();
      const d = Math.hypot(r.left + r.width / 2 - cx, r.top + r.height / 2 - cy);
      if (d < best) { best = d; n = c; }
    }
  }
  if (!n) return false;
  focusEl(n);
  return true;
}

if (TV) {
  document.addEventListener('focusout', (e) => {
    if (e.relatedTarget || e.target === document.body) return; // moving on to another control
    const t = e.target;
    lastFocus = { node: t, key: t.dataset?.k, rect: t.getBoundingClientRect() };
    clearInterval(focusRescue);
    let tries = 0;
    // Settled a moment later: a whole app losing focus (a system dialog) keeps its activeElement.
    focusRescue = setInterval(() => {
      if (!focusLost() || recoverFocus() || ++tries > 150) clearInterval(focusRescue); // up to 30 s
    }, 200);
  });
  document.addEventListener('focusin', () => clearInterval(focusRescue));
}

// After a long press opens a menu, the still-held OK must not activate the menu's first item.
let swallowEnterUntilUp = false;
for (const type of ['keydown', 'keypress', 'keyup']) {
  window.addEventListener(type, (e) => {
    if (!swallowEnterUntilUp || e.key !== 'Enter') return;
    e.preventDefault();
    e.stopImmediatePropagation();
    if (type === 'keyup') {
      // This keyup never reaches the OK handlers below, so reset their state here.
      swallowEnterUntilUp = false;
      enterDownAt = 0;
      longPressFired = false;
    }
  }, true);
}

/** Open [n]'s menu. [held]: OK is still down, so swallow it until it is released. */
function openContextFor(n, held = false) {
  let owner = n;
  while (owner && !owner._contextMenu) owner = owner.parentElement;
  if (!owner) return;
  if (held) swallowEnterUntilUp = true;
  const r = n.getBoundingClientRect();
  owner._contextMenu({
    preventDefault() {}, stopPropagation() {},
    clientX: r.left + Math.min(r.width / 2, 80), clientY: r.top + r.height / 2,
  });
}

const DIRS = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' };
const LONG_PRESS_MS = 400; // Android's own long-press timeout; a normal OK click is well under it
let longPressFired = false;
let enterDownAt = 0;
let lastInput = Date.now();

// OK / Enter on a card, row or queue item. On the TV it fires on release, so holding it can open
// the item's menu instead; elsewhere (a keyboard) it acts at once.
document.addEventListener('keydown', (e) => {
  lastInput = Date.now();
  if (e.key !== 'Enter' || e.defaultPrevented) return;
  const t = document.activeElement;
  if (!t || !t.matches(COMPOUND + ', [role="button"]')) return;
  e.preventDefault();
  if (!TV) { if (!e.repeat) t.click(); return; }
  // Held: either flagged as a repeat, or simply a second keydown before any keyup (how Android
  // delivers a long press to the WebView, whatever KeyboardEvent.repeat says).
  if (e.repeat || enterDownAt) {
    if (!longPressFired) { longPressFired = true; openContextFor(t, true); }
    return;
  }
  longPressFired = false;
  enterDownAt = Date.now();
});

// Remotes differ in whether holding OK repeats, so the hold is also measured.
document.addEventListener('keyup', (e) => {
  if (!TV || e.key !== 'Enter') return;
  const t = document.activeElement;
  if (t && t.matches(COMPOUND + ', [role="button"]') && !longPressFired) {
    if (enterDownAt && Date.now() - enterDownAt >= LONG_PRESS_MS) openContextFor(t);
    else t.click();
  }
  longPressFired = false;
  enterDownAt = 0;
});

if (TV) {
  document.addEventListener('keydown', (e) => {
    if (e.defaultPrevented) return; // e.g. the search box walking its suggestions
    if (e.key === 'ContextMenu' || e.key === 'Menu') {
      e.preventDefault();
      const t = document.activeElement;
      if (t && t !== document.body) openContextFor(t);
      return;
    }
    const dir = DIRS[e.key];
    if (!dir) return;
    const a = document.activeElement;
    const isText = a && a.tagName === 'INPUT' && a.type !== 'range';
    const isRange = a && a.tagName === 'INPUT' && a.type === 'range';
    if ((isText || isRange) && (dir === 'left' || dir === 'right')) {
      if (isRange) {
        // A remote's Left/Right make big, useful steps: 10 s on the seek bar, 5 % on volume.
        e.preventDefault();
        const step = dir === 'right' ? 1 : -1;
        if (a.closest('.seek')) cmd.seek(Math.max(0, positionNow() + step * 10_000));
        else {
          // Volume in 5 % steps; other sliders (effect strengths) by their own step.
          const min = +a.min || 0, max = +(a.max || 100);
          const by = a.closest('.volume') ? 5 : +a.step || (max - min) / 20;
          a.value = Math.max(min, Math.min(max, +a.value + step * by));
          a.dispatchEvent(new Event('input'));
        }
      }
      return; // text fields keep Left/Right for the caret
    }
    e.preventDefault();
    if (focusLost()) return recoverFocus(true) || focusFirst();
    focusEl(nearest(a, dir));
  });

  document.addEventListener('pointerdown', () => { lastInput = Date.now(); }, { passive: true });

  // The logo would be the WebView's default first stop; Home is right below it.
  $('.brand')?.setAttribute('tabindex', '-1');
  // When the WebView takes focus it parks it on the first element: move it to the page.
  window.addEventListener('focus', () => setTimeout(() => {
    if (focusLost() || document.activeElement?.closest('#sidebar')) focusFirst();
  }, 0));

  // A TV left alone while music plays turns into the now-playing screen.
  setInterval(() => {
    if (state?.playing && state.current && !npOpen && $('#menu').hidden && $('#modal').hidden &&
        Date.now() - lastInput > 60_000) {
      openNowPlaying();
    }
  }, 5000);
}

/** Called by the TV app on the remote's Back key. True when the page handled it. */
window.tvBack = () => {
  lastInput = Date.now();
  if (!$('#menu').hidden) { closeMenu(); return true; }
  if (!$('#modal').hidden) {
    if (signinOpen) closeSignIn(true);
    else if ($('#modal').onclick) $('#modal').onclick(); // a dialog's own close (it may be waiting for an answer)
    else $('#modal').hidden = true;
    focusFirst();
    return true;
  }
  const vol = $('#np .volume.open');
  if (npOpen && vol) { focusEl($('button', vol)); vol.classList.remove('open'); return true; }
  // The queue beside the player (landscape): Back closes the queue first, back to the player.
  if (npOpen && queueOpen) { toggleQueue(); focusEl($('#np .play-btn')); return true; }
  if (npOpen && lyricsView.isOpen) { lyricsView.toggle(false); return true; }
  if (npOpen) { closeNowPlaying(); focusEl($('#bar .txt')); return true; }
  if (queueOpen) { toggleQueue(); return true; }
  if (location.hash && location.hash !== '#/' && location.hash !== '#') { history.back(); return true; }
  return false;
};

/** Scan-to-connect, for the TV: the address phones should open, as a QR code. */
async function pageConnect() {
  const info = await apiGet('info', { fresh: true });
  if (info.localOnly) {
    return el('div.connect',
      el('h1.page-title', 'Control from your phone'),
      el('p', 'Lune plays on this screen only: other devices on the network can’t connect. Allow it here (or in Settings), and a code to scan appears.'),
      el('button.btn.primary', {
        type: 'button',
        onclick: async () => {
          await apiPost('settings', { allowNetwork: true });
          toast('Network control on');
          // The TV starts listening on the network a moment after answering.
          setTimeout(route, 1500);
        },
      }, icon('qr', 'sm'), 'Allow control from other devices'));
  }
  return el('div.connect',
    el('h1.page-title', 'Control from your phone'),
    el('div.connect-body',
      info.url && el('img.qr', { src: '/api/qr.svg?' + q({ text: info.url }), alt: 'QR code for ' + info.url }),
      el('div',
        el('p', 'Scan the code with your phone’s camera, or type this address into any browser on the same Wi-Fi:'),
        el('div.url', info.url || 'No network connection'),
        el('p.muted', 'Every phone and computer on the network can control the music.'))));
}

/* ================================================================ sound */

// The TV's sound: Limusic's "Tempo, Pitch & Reverb" (presets first, then the controls, the
// reverb's engineering ones folded away), and a stereo-to-surround upmix. All of it is the TV's
// (AudioFx): set from any device, heard from the TV's speakers.

const DEFAULT_REVERB = { enabled: false, preset: 3, dry: 100, wet: 25, decay: 1.1, preDelay: 0, damping: 8000, reflections: 100 };
const ROOMS = ['Small room', 'Medium room', 'Large room', 'Medium hall', 'Large hall', 'Plate'];
const ROOM_DECAYS = [0.4, 0.7, 1.1, 1.8, 3.2, 1.8];
/** Reverb on, in [room] at its natural length: picking a room undoes a length fine-tune. */
const withRoom = (reverb, room) => ({ ...reverb, enabled: true, preset: room, decay: ROOM_DECAYS[room - 1] });

// Limusic's one-tap sounds. Slowed and nightcore shift pitch with speed the way a record does.
const SOUND_PRESETS = [
  { id: 'original', name: 'Original', hint: 'The song as it was released', speed: 1, semitones: 0, reverb: DEFAULT_REVERB },
  { id: 'slowed', name: 'Slowed + reverb', hint: 'Slower and deeper, in a big room', speed: 0.85, semitones: -3, reverb: { ...withRoom(DEFAULT_REVERB, 4), wet: 40 } },
  { id: 'nightcore', name: 'Nightcore', hint: 'Faster and higher, with a touch of reverb', speed: 1.2, semitones: 3, reverb: { ...withRoom(DEFAULT_REVERB, 6), wet: 15, decay: 1.2, preDelay: 20 } },
  { id: 'practice', name: 'Practice', hint: 'Slower, in the same key', speed: 0.75, semitones: 0, reverb: DEFAULT_REVERB },
  { id: 'hall', name: 'Concert hall', hint: 'As if it were playing live', speed: 1, semitones: 0, reverb: withRoom(DEFAULT_REVERB, 5) },
];
const REVERB_KEYS = ['enabled', 'preset', 'dry', 'wet', 'decay', 'preDelay', 'damping', 'reflections'];

/** What you hear: a switched-off reverb's settings make no difference to it. */
function sameSound(a, b) {
  if (Math.abs(a.speed - b.speed) > 1e-6 || a.semitones !== b.semitones || !!a.reverb.enabled !== !!b.reverb.enabled) return false;
  return !a.reverb.enabled || REVERB_KEYS.every((k) => a.reverb[k] === b.reverb[k]);
}

// --- surround -------------------------------------------------------------------------------

// Android's channel order: FL FR FC LFE BL BR, then SL SR for 7.1. In 5.1, BL/BR are the surrounds.
const SPEAKERS = {
  '5.1': ['Front left', 'Front right', 'Centre', 'Subwoofer (LFE)', 'Surround left', 'Surround right'],
  '7.1': ['Front left', 'Front right', 'Centre', 'Subwoofer (LFE)', 'Rear left', 'Rear right', 'Side left', 'Side right'],
};
const ch = (l, r, delay = 0, lowpass = 0) => ({ l, r, delay, lowpass });

/**
 * Matrix presets. The Pro Logic ones are passive decodes of Dolby's matrix (Pro Logic: one mono
 * surround, L−R, delayed and band-limited; Pro Logic II: stereo surrounds from its encoding
 * coefficients 0.8165 / 0.5774; IIx adds the rear pair) without Dolby's steering logic.
 */
const UPMIX_PRESETS = [
  {
    id: 'pl2movie', name: 'Pro Logic II Movie', hint: 'Dialogue in the centre, a delayed, softened surround field', gainDb: -3,
    '5.1': [ch(1, 0), ch(0, 1), ch(0.707, 0.707), ch(0.5, 0.5, 0, 120), ch(0.8165, -0.5774, 10, 7000), ch(-0.5774, 0.8165, 10, 7000)],
    '7.1': [ch(1, 0), ch(0, 1), ch(0.707, 0.707), ch(0.5, 0.5, 0, 120), ch(0.5, -0.5, 20, 7000), ch(0.5, -0.5, 20, 7000), ch(0.8165, -0.5774, 10, 7000), ch(-0.5774, 0.8165, 10, 7000)],
  },
  {
    id: 'pl2music', name: 'Pro Logic II Music', hint: 'A wider front with a softer centre, full-range surrounds', gainDb: -3,
    '5.1': [ch(1, 0), ch(0, 1), ch(0.5, 0.5), ch(0.5, 0.5, 0, 80), ch(0.8165, -0.5774, 0, 12000), ch(-0.5774, 0.8165, 0, 12000)],
    '7.1': [ch(1, 0), ch(0, 1), ch(0.5, 0.5), ch(0.5, 0.5, 0, 80), ch(0.6, -0.4, 10, 10000), ch(-0.4, 0.6, 10, 10000), ch(0.8165, -0.5774, 0, 12000), ch(-0.5774, 0.8165, 0, 12000)],
  },
  {
    id: 'pl', name: 'Pro Logic', hint: 'The original: one mono surround, delayed 20 ms, up to 7 kHz', gainDb: -3,
    '5.1': [ch(1, 0), ch(0, 1), ch(0.707, 0.707), ch(0.5, 0.5, 0, 120), ch(0.5, -0.5, 20, 7000), ch(0.5, -0.5, 20, 7000)],
    '7.1': [ch(1, 0), ch(0, 1), ch(0.707, 0.707), ch(0.5, 0.5, 0, 120), ch(0.5, -0.5, 20, 7000), ch(0.5, -0.5, 20, 7000), ch(0.5, -0.5, 15, 7000), ch(0.5, -0.5, 15, 7000)],
  },
  {
    id: 'allstereo', name: 'Stereo on all speakers', hint: 'Left on every left speaker, right on every right one', gainDb: 0,
    '5.1': [ch(1, 0), ch(0, 1), ch(0.35, 0.35), ch(0.5, 0.5, 0, 120), ch(0.8, 0), ch(0, 0.8)],
    '7.1': [ch(1, 0), ch(0, 1), ch(0.35, 0.35), ch(0.5, 0.5, 0, 120), ch(0.8, 0), ch(0, 0.8), ch(0.8, 0), ch(0, 0.8)],
  },
  {
    id: 'dialogue', name: 'Voice focus', hint: 'More centre, a quiet ambience behind', gainDb: -2,
    '5.1': [ch(0.7, 0), ch(0, 0.7), ch(0.8, 0.8), ch(0.5, 0.5, 0, 120), ch(0.3, -0.15, 15, 6000), ch(-0.15, 0.3, 15, 6000)],
    '7.1': [ch(0.7, 0), ch(0, 0.7), ch(0.8, 0.8), ch(0.5, 0.5, 0, 120), ch(0.25, -0.25, 20, 6000), ch(0.25, -0.25, 20, 6000), ch(0.3, -0.15, 15, 6000), ch(-0.15, 0.3, 15, 6000)],
  },
];

/** A slider row (the setting-slider look); [onChange] at most every 250 ms. */
function rangeRow(title, desc, { key, min, max, step, value, text, onChange }) {
  const range = el('input', { type: 'range', min, max, step, value, 'aria-label': title, dataset: { k: key } });
  const label = el('span.setting-value');
  const show = () => {
    label.textContent = text(+range.value);
    range.style.setProperty('--p', `${((+range.value - min) / (max - min)) * 100}%`);
  };
  const send = debounce(() => onChange(+range.value), 250);
  range.addEventListener('input', () => { show(); send(); });
  show();
  return el('div.setting.strength',
    el('div.setting-text', el('div.setting-title', title), desc && el('div.setting-desc', desc)),
    el('div.setting-slider', range, label));
}

let soundFineOpen = false;

function pageSound() {
  const root = el('div.settings.sound');
  const a = () => state?.audio || { speed: 1, semitones: 0, reverb: DEFAULT_REVERB, upmix: { layout: 'stereo', channels: [] }, presets: [] };

  // Rebuilt after a change that moves other controls (a preset, a room, the layout); focus stays
  // on the control it was on, for the remote.
  const redraw = () => {
    const k = document.activeElement?.dataset?.k;
    root.replaceChildren(...build());
    if (k) root.querySelector(`[data-k="${CSS.escape(k)}"]`)?.focus({ preventScroll: true });
  };
  const save = (changes, rebuild = false) => apiPost('audio', changes).then(() => { if (rebuild) redraw(); }).catch(() => {});

  function build() {
    const s = a();
    const rv = { ...DEFAULT_REVERB, ...s.reverb };
    const current = { speed: s.speed, semitones: s.semitones, reverb: rv };
    const saved = s.presets || [];
    const section = (title, ...rows) => el('section.settings-group', el('h2', title), ...rows);
    const applyPreset = (p) => save({ speed: p.speed, semitones: p.semitones, reverb: { ...p.reverb } }, true);

    // --- presets
    const chips = [
      ...SOUND_PRESETS.map((p) => el('button.chip', {
        type: 'button', title: p.hint, class: sameSound(current, p) ? 'active' : '', dataset: { k: 'p-' + p.id },
        onclick: () => applyPreset(p),
      }, p.name)),
      ...saved.map((p, i) => el('span.chip-pair',
        el('button.chip', { type: 'button', class: sameSound(current, p) ? 'active' : '', dataset: { k: 'u-' + i }, onclick: () => applyPreset(p) }, p.name),
        el('button.chip.chip-x', {
          type: 'button', title: `Delete ${p.name}`, 'aria-label': `Delete ${p.name}`, dataset: { k: 'ux-' + i },
          onclick: () => save({ presets: saved.filter((_, j) => j !== i) }, true),
        }, icon('close', 'sm')))),
    ];
    const nameInput = el('input.text-input', { type: 'text', maxLength: 80, placeholder: 'Preset name', 'aria-label': 'Preset name', dataset: { k: 'name' } });
    const changed = !SOUND_PRESETS.concat(saved).some((p) => sameSound(current, p));
    const saveRow = el('div.setting',
      el('div.setting-text',
        el('div.setting-title', 'Save as preset'),
        el('div.setting-desc', changed ? 'Keep what you hear now for later' : 'Change something below first')),
      el('div.setting-inline', nameInput,
        el('button.btn', {
          type: 'button', disabled: !changed, dataset: { k: 'save' },
          onclick: () => {
            const name = nameInput.value.trim();
            if (!name) { nameInput.focus(); return; }
            const rest = saved.filter((p) => p.name.toLowerCase() !== name.toLowerCase());
            save({ presets: [...rest, { name, speed: s.speed, semitones: s.semitones, reverb: rv }] }, true)
              .then(() => toast(`Saved “${name}”`));
          },
        }, 'Save')));

    // --- tempo and pitch
    const tempo = rangeRow('Tempo', 'Faster or slower, in the same key.', {
      key: 'speed', min: 0.5, max: 2, step: 0.05, value: s.speed,
      text: (v) => (Math.abs(v - 1) < 1e-6 ? 'Normal' : `${v.toFixed(2)}×`),
      onChange: (v) => save({ speed: v }),
    });
    const pitch = rangeRow('Pitch', 'Higher or lower, at the same tempo.', {
      key: 'semitones', min: -12, max: 12, step: 1, value: s.semitones,
      text: (v) => (v === 0 ? 'Normal' : `${v > 0 ? '+' : '−'}${Math.abs(v)} semitone${Math.abs(v) === 1 ? '' : 's'}`),
      onChange: (v) => save({ semitones: v }),
    });

    // --- reverb
    const setReverb = (patch, rebuild = false) => save({ reverb: { ...rv, ...patch } }, rebuild);
    const reverbRows = [
      switchRow('Reverb', 'Make it sound like it’s playing in a room.', rv.enabled, (v) => setReverb({ enabled: v }, true)),
    ];
    if (rv.enabled) {
      reverbRows.push(
        choiceRow('Room', ROOMS.map((name, i) => [String(i + 1), name, `${name}, ${ROOM_DECAYS[i]} s`]), String(rv.preset),
          (v) => save({ reverb: withRoom(rv, +v) }, true)),
        rangeRow('Amount', null, { key: 'wet', min: 0, max: 100, step: 1, value: rv.wet, text: (v) => `${v} %`, onChange: (v) => setReverb({ wet: v }) }));
      const fine = el('details.setting-more', { open: soundFineOpen, ontoggle: (e) => { soundFineOpen = e.target.open; } },
        el('summary', { dataset: { k: 'fine' } }, 'More reverb settings'),
        rangeRow('Song level', 'How loud the song itself is, under the reverb.', { key: 'dry', min: 0, max: 100, step: 1, value: rv.dry, text: (v) => `${v} %`, onChange: (v) => setReverb({ dry: v }) }),
        rangeRow('Length', 'How long the reverb lingers after each sound.', { key: 'decay', min: 0.1, max: 10, step: 0.1, value: rv.decay, text: (v) => `${v.toFixed(1)} s`, onChange: (v) => setReverb({ decay: Math.round(v * 10) / 10 }) }),
        rangeRow('Pre-delay', 'A short gap before the reverb starts. More sounds like a bigger room.', { key: 'preDelay', min: 0, max: 200, step: 5, value: rv.preDelay, text: (v) => `${v} ms`, onChange: (v) => setReverb({ preDelay: v }) }),
        rangeRow('Brightness', 'Lower makes the reverb darker. The song itself is unaffected.', { key: 'damping', min: 500, max: 20000, step: 250, value: rv.damping, text: (v) => (v >= 1000 ? `${(v / 1000).toFixed(v % 1000 ? 2 : 0)} kHz` : `${v} Hz`), onChange: (v) => setReverb({ damping: v }) }),
        rangeRow('Early reflections', 'How much you hear of the first echoes off the walls.', { key: 'reflections', min: 0, max: 100, step: 1, value: rv.reflections, text: (v) => `${v} %`, onChange: (v) => setReverb({ reflections: v }) }));
      reverbRows.push(fine);
    }

    const reset = el('div.setting',
      el('div.setting-text', el('div.setting-title', 'Reset all'), el('div.setting-desc', 'Normal tempo and pitch, reverb off. The equalizer and surround settings stay.')),
      el('button.btn', { type: 'button', dataset: { k: 'reset' }, onclick: () => save({ reset: true }, true) }, 'Reset'));

    return [
      el('h1.page-title', 'Sound'),
      el('p.muted.page-intro', `Applies to everything ${PLAYER} plays, set from any device, until you change it back.`),
      section('Presets', el('div.setting-choices.wrap', chips), saveRow),
      section('Tempo & pitch', tempo, pitch),
      equalizerSection(s.eq || { enabled: false, preset: 'flat', preamp: 0, gains: EQ_BANDS.map(() => 0) }, save, section, s.eqPresets || []),
      section('Reverb', ...reverbRows),
      surroundSection(s.upmix || { layout: 'stereo', channels: [] }, s.output || {}, save, section, s.upmixPresets || []),
      el('section.settings-group', reset),
    ];
  }

  root.replaceChildren(...build());
  return root;
}

/**
 * Presets saved on the TV (AudioFx's `eqPresets`, `upmixPresets`): a chip for each, which applies
 * it (✕ deletes it), and a row to save what is set now under a name (the same name replaces it).
 * [list]: the state's key, also the controls' focus keys. [same](p): p is what's set now.
 * [current](): what to save, read at the click, so changes still on their way are in it.
 */
function savedPresets({ list, saved, same, current, apply, save, what, label = (p) => p.name }) {
  const chips = saved.length ? el('div.setting-choices.wrap.saved-presets', saved.map((p, i) => el('span.chip-pair',
    el('button.chip', { type: 'button', class: same(p) ? 'active' : '', dataset: { k: `${list}-${i}` }, onclick: () => apply(p) }, label(p)),
    el('button.chip.chip-x', {
      type: 'button', title: `Delete ${p.name}`, 'aria-label': `Delete ${p.name}`, dataset: { k: `${list}-x-${i}` },
      onclick: () => save({ [list]: saved.filter((_, j) => j !== i) }, true),
    }, icon('close', 'sm'))))) : null;
  const input = el('input.text-input', { type: 'text', maxLength: 80, placeholder: 'Preset name', 'aria-label': `${what} preset name`, dataset: { k: `${list}-name` } });
  const store = () => {
    const name = input.value.trim();
    if (!name) { input.focus(); return; }
    const rest = saved.filter((p) => p.name.toLowerCase() !== name.toLowerCase());
    save({ [list]: [...rest, { ...current(), name }] }, true).then(() => toast(`Saved “${name}”`));
  };
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); store(); } });
  const saveRow = el('div.setting',
    el('div.setting-text',
      el('div.setting-title', `Save ${what} as preset`),
      el('div.setting-desc', `Keep these ${what} settings to come back to. Saved on ${PLAYER}, for every device.`)),
    el('div.setting-inline', input, el('button.btn', { type: 'button', dataset: { k: `${list}-save` }, onclick: store }, 'Save')));
  return { chips, saveRow };
}

const near = (a, b) => Math.abs((+a || 0) - (+b || 0)) < 0.01;

// --- equalizer --------------------------------------------------------------------------------

// One peaking filter per octave band, 1.5 octaves wide so neighbours blend into a smooth curve,
// each one's gain solved for the curve to pass through every band's setting: EqualizerProcessor
// on the app side, same widths, formulas and solver, so the curve drawn here is the one heard.
const EQ_BANDS = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000];
const EQ_BW = 1.5; // octaves (EqualizerProcessor.BANDWIDTH)
const EQ_RATE = 48000;
const EQ_PRESETS = [
  ['flat', 'Flat', 'No change: the song as mixed.', 0, [0, 0, 0, 0, 0, 0, 0, 0, 0, 0]],
  ['bass', 'Bass boost', 'More low end, for small speakers or quiet listening.', -4, [6, 5, 4, 2, 0, 0, 0, 0, 0, 0]],
  ['bassCut', 'Bass cut', 'Less boom: for a resonant room or a subwoofer that is too much.', 0, [-6, -5, -4, -2, 0, 0, 0, 0, 0, 0]],
  ['treble', 'Treble boost', 'Brighter and crisper.', -4, [0, 0, 0, 0, 0, 0, 2, 4, 5, 6]],
  ['vocal', 'Vocal', 'Voices forward, the low end held back.', -3, [-2, -2, -1, 1, 3, 4, 4, 3, 1, 0]],
  ['rock', 'Rock', 'Punchy lows and bright highs, a slightly scooped middle.', -4, [5, 4, 3, 1, -1, -1, 1, 3, 4, 5]],
  ['pop', 'Pop', 'A lifted middle around the voice.', -3, [-1, 0, 2, 4, 5, 4, 2, 0, -1, -1]],
  ['jazz', 'Jazz', 'Warm lows, airy highs.', -3, [4, 3, 1, 2, -1, -1, 0, 1, 3, 4]],
  ['classical', 'Classical', 'Gentle lift at both ends, the middle left natural.', -3, [4, 3, 2, 1, 0, 0, 0, 2, 3, 4]],
  ['electronic', 'Electronic', 'Deep sub-bass and sparkle.', -4, [6, 5, 2, 0, -2, 1, 0, 2, 4, 5]],
  ['loudness', 'Loudness', 'Bass and treble lifted, the way ears hear quiet music.', -4, [6, 4, 1, 0, -1, 0, 0, 1, 4, 6]],
  ['speakers', 'Small speakers', 'For TV and laptop speakers: no sub-bass they would only distort, more warmth and presence.', -2, [-6, -3, 2, 3, 1, 0, 1, 2, 1, 0]],
  ['night', 'Late night', 'Clear dialogue and voices, gentle on the low end.', 0, [-4, -3, -2, 0, 1, 2, 3, 2, 0, -1]],
];

const bandName = (hz) => (hz >= 1000 ? `${hz / 1000} kHz` : `${hz} Hz`);
const dbText = (v) => (Math.abs(v) < 0.05 ? '0 dB' : `${v > 0 ? '+' : '−'}${Math.abs(v).toFixed(Number.isInteger(v) ? 0 : 1)} dB`);

/** One band's peaking filter ([f] Hz, [g] dB, EQ_BW octaves; RBJ's BW form) at [hz], in dB. */
function eqBandDb(f, g, hz, rate = EQ_RATE) {
  if (Math.abs(g) < 1e-9) return 0;
  const A = 10 ** (g / 40), w0 = (2 * Math.PI * f) / rate;
  const alpha = Math.sin(w0) * Math.sinh((Math.LN2 / 2) * EQ_BW * (w0 / Math.sin(w0)));
  const c = Math.cos(w0), a0 = 1 + alpha / A;
  const b0 = (1 + alpha * A) / a0, b1 = (-2 * c) / a0, b2 = (1 - alpha * A) / a0, a1 = b1, a2 = (1 - alpha / A) / a0;
  const w = (2 * Math.PI * hz) / rate;
  const cw = Math.cos(w), c2 = Math.cos(2 * w), sw = Math.sin(w), s2 = Math.sin(2 * w);
  const nr = b0 + b1 * cw + b2 * c2, ni = -(b1 * sw + b2 * s2);
  const dr = 1 + a1 * cw + a2 * c2, di = -(a1 * sw + a2 * s2);
  return 10 * Math.log10((nr * nr + ni * ni) / (dr * dr + di * di));
}

/** a · x = b, Gaussian elimination with partial pivoting (EqualizerProcessor.solve). */
function eqSolve(a, b) {
  const n = b.length;
  const m = a.map((row, i) => [...row, b[i]]);
  for (let col = 0; col < n; col++) {
    let p = col;
    for (let r = col + 1; r < n; r++) if (Math.abs(m[r][col]) > Math.abs(m[p][col])) p = r;
    [m[col], m[p]] = [m[p], m[col]];
    const pivot = m[col][col];
    if (Math.abs(pivot) < 1e-12) continue;
    for (let r = 0; r < n; r++) {
      if (r === col) continue;
      const f = m[r][col] / pivot;
      if (f) for (let k = col; k <= n; k++) m[r][k] -= f * m[col][k];
    }
  }
  return m.map((row, i) => (Math.abs(row[i]) < 1e-12 ? 0 : row[n] / row[i]));
}

/**
 * The filters' gains for the curve to pass through [target] (dB per band) at each band's centre
 * (EqualizerProcessor.filterGains): an interaction matrix at a 12 dB prototype, solved, refined
 * three times against the real response, clamped to ±24 dB.
 */
function eqFilterGains(target) {
  if (target.every((t) => Math.abs(t || 0) < 0.01)) return EQ_BANDS.map(() => 0);
  const P = 12;
  const B = EQ_BANDS.map((fi) => EQ_BANDS.map((fj) => eqBandDb(fj, P, fi) / P));
  const t = EQ_BANDS.map((_, i) => +target[i] || 0);
  const g = eqSolve(B, t);
  for (let it = 0; it < 3; it++) {
    const err = EQ_BANDS.map((fi, i) => t[i] - EQ_BANDS.reduce((s, fj, j) => s + eqBandDb(fj, g[j], fi), 0));
    const d = eqSolve(B, err);
    for (let j = 0; j < g.length; j++) g[j] = Math.max(-24, Math.min(24, g[j] + d[j]));
  }
  return g;
}

/** The equalizer's response at [hz] (dB), for filters set to [filterGains] (eqFilterGains). */
function eqResponse(filterGains, hz) {
  return EQ_BANDS.reduce((s, f, i) => s + eqBandDb(f, filterGains[i] || 0, hz), 0);
}

/** The curve, with a 0 dB line and ±12 dB guides; [update] redraws it for new gains. */
function eqGraph(gains) {
  const W = 600, H = 150, TOP = 15, MAX = 15;
  const ns = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', `0 0 ${W} ${H + 18}`);
  svg.setAttribute('class', 'eq-graph');
  svg.setAttribute('aria-hidden', 'true');
  const x = (hz) => (Math.log10(hz / 20) / Math.log10(20000 / 20)) * W;
  const y = (db) => TOP + ((MAX - Math.max(-MAX, Math.min(MAX, db))) / (2 * MAX)) * (H - TOP);
  const add = (tag, attrs) => {
    const n = document.createElementNS(ns, tag);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
    svg.appendChild(n);
    return n;
  };
  for (const db of [12, 0, -12]) add('line', { x1: 0, x2: W, y1: y(db), y2: y(db), class: db ? 'guide' : 'zero' });
  EQ_BANDS.forEach((f) => {
    const t = add('text', { x: x(f), y: H + 14, class: 'label' });
    t.textContent = f >= 1000 ? `${f / 1000}k` : String(f);
  });
  const fill = add('path', { class: 'fill' });
  const line = add('path', { class: 'curve' });
  // Each band's setting, which the curve passes through.
  const dots = EQ_BANDS.map((f) => add('circle', { cx: x(f), r: 3.5, class: 'point' }));
  const update = (g) => {
    const fg = eqFilterGains(g);
    const pts = [];
    for (let i = 0; i <= 120; i++) {
      const hz = 20 * 1000 ** (i / 120);
      pts.push(`${x(hz).toFixed(1)},${y(eqResponse(fg, hz)).toFixed(1)}`);
    }
    line.setAttribute('d', `M${pts.join('L')}`);
    fill.setAttribute('d', `M0,${y(0)}L${pts.join('L')}L${W},${y(0)}Z`);
    dots.forEach((d, i) => d.setAttribute('cy', y(+g[i] || 0).toFixed(1)));
  };
  update(gains);
  return { node: el('div.eq-graph-wrap', svg), update };
}

function equalizerSection(eq, save, section, saved = []) {
  const gains = EQ_BANDS.map((_, i) => +(eq.gains?.[i] ?? 0));
  let preamp = +(eq.preamp ?? 0);
  let preset = eq.preset || 'flat';
  const send = (rebuild = false) => save({ eq: { enabled: true, preset, preamp, gains: [...gains] } }, rebuild);
  const rows = [
    switchRow('Equalizer', 'Shape the tone: more bass, clearer voices, or what suits your speakers.', eq.enabled,
      (v) => save({ eq: { ...eq, enabled: v } }, true)),
  ];
  if (!eq.enabled) return section('Equalizer', ...rows);

  const graph = eqGraph(gains);
  // A band moved by hand: the preset becomes Custom (marked without rebuilding the sliders).
  const markCustom = () => {
    if (preset === 'custom') return;
    preset = 'custom';
    for (const b of presetRow.querySelectorAll('.chip')) {
      const on = b.dataset.k === 'c-Preset-custom';
      b.classList.toggle('active', on);
      b.setAttribute('aria-pressed', String(on));
    }
  };
  const known = EQ_PRESETS.some(([id]) => id === preset);
  const presetRow = choiceRow('Preset', [...EQ_PRESETS.map(([id, name, hint]) => [id, name, hint]), ['custom', 'Custom', 'Your own curve, set with the sliders below.']],
    known ? preset : 'custom', (id) => {
      const p = EQ_PRESETS.find(([pid]) => pid === id);
      if (!p) { preset = 'custom'; send(); return; }
      preset = id;
      preamp = p[3];
      p[4].forEach((g, i) => { gains[i] = g; });
      send(true);
    });
  const mine = savedPresets({
    list: 'eqPresets', saved, save, what: 'equalizer',
    same: (p) => near(p.preamp, eq.preamp) && EQ_BANDS.every((_, i) => near(p.gains?.[i], eq.gains?.[i])),
    current: () => ({ preamp, gains: [...gains] }),
    apply: (p) => save({ eq: { enabled: true, preset: 'custom', preamp: p.preamp, gains: [...p.gains] } }, true),
  });
  rows.push(presetRow, mine.chips, graph.node);
  rows.push(rangeRow('Preamp', 'Turn it down to make room for boosts, so loud passages don’t have to be held back.', {
    key: 'eq-preamp', min: -12, max: 6, step: 0.5, value: preamp, text: dbText,
    onChange: (v) => { preamp = v; send(); },
  }));
  const bands = el('div.eq-bands', EQ_BANDS.map((hz, i) => rangeRow(bandName(hz), null, {
    key: `eq-${i}`, min: -12, max: 12, step: 0.5, value: gains[i],
    text: (v) => { if (gains[i] !== v) { gains[i] = v; graph.update(gains); markCustom(); } return dbText(v); },
    onChange: () => send(),
  })));
  rows.push(bands, mine.saveRow);
  return section('Equalizer', ...rows);
}

function surroundSection(u, output, save, section, saved = []) {
  const layout = u.layout || 'stereo';
  const matrixFor = (preset, lay) => preset[lay].map((c) => ({ ...c }));
  const pick = (lay, presetId) => {
    if (lay === 'stereo') return save({ upmix: { layout: 'stereo', preset: '' } }, true);
    const p = UPMIX_PRESETS.find((x) => x.id === presetId) || UPMIX_PRESETS[0];
    return save({ upmix: { layout: lay, preset: p.id, gainDb: p.gainDb, channels: matrixFor(p, lay) } }, true);
  };

  const rows = [];
  // Where the music goes: the outputs connected to the TV, or Android's own choice.
  const devices = output.devices || [];
  const selected = output.selected || '';
  if (devices.length > 1 || selected) {
    const channels = (d) => {
      const max = d.channelCounts?.length ? Math.max(...d.channelCounts) : 0;
      return max ? ` Takes up to ${max} channels.` : '';
    };
    const choices = [
      ['', 'Automatic', 'Wherever Android sends sound: usually the most recently connected output.'],
      ...devices.map((d) => [d.id, d.name ? `${d.type} · ${d.name}` : d.type, `${d.type}${d.name ? ` (${d.name})` : ''}.${channels(d)}`]),
    ];
    if (output.missing) choices.push([selected, 'Not connected', 'The output picked before isn’t connected now: sound goes where Android sends it until it’s back.']);
    rows.push(choiceRow('Output', choices, selected, (v) => save({ outputDevice: v }, true)));
  }
  rows.push(
    choiceRow('Speakers', [
      ['stereo', 'Stereo', 'As recorded: two channels.'],
      ['5.1', '5.1', 'Six channels: front left, right and centre, two surrounds and a subwoofer.'],
      ['7.1', '7.1', 'Eight channels: 5.1 plus a pair of rear speakers.'],
    ], layout, (v) => pick(v, u.preset)),
  );

  // What the TV's audio output says it takes. Fewer channels: Android mixes the rest back down.
  const counts = output.channelCounts || [];
  const max = counts.length ? Math.max(...counts) : 0;
  const wanted = layout === '7.1' ? 8 : layout === '5.1' ? 6 : 2;
  if (output.device) {
    const text = max
      ? `${output.device}${output.name ? ` (${output.name})` : ''} takes up to ${max} channels.`
      : `${output.device}${output.name ? ` (${output.name})` : ''}: channel count not reported.`;
    const warn = wanted > 2 && max && max < wanted;
    rows.push(el('p.setting-note', { class: warn ? 'warn' : '' },
      text, warn ? ' The extra channels will be mixed back down to what it can play.' : ''));
  }

  if (layout !== 'stereo') {
    const custom = !UPMIX_PRESETS.some((p) => p.id === u.preset);
    rows.push(choiceRow('Upmix', [
      ...UPMIX_PRESETS.map((p) => [p.id, p.name, p.hint]),
      ['custom', 'Custom', 'Your own matrix, below.'],
    ], custom ? 'custom' : u.preset, (v) => { if (v !== 'custom') pick(layout, v); else save({ upmix: { ...u, preset: 'custom' } }, true); }));
  }

  // Saved matrices, of any layout: one of another layout switches to it.
  const sameChannels = (a = [], b = []) => a.length === b.length &&
    a.every((c, i) => ['l', 'r', 'delay', 'lowpass'].every((k) => near(c[k], b[i]?.[k])));
  const mine = savedPresets({
    list: 'upmixPresets', saved, save, what: 'upmix',
    label: (p) => (p.layout === layout ? p.name : `${p.name} · ${p.layout}`),
    same: (p) => p.layout === layout && near(p.gainDb, u.gainDb) && sameChannels(p.channels, u.channels),
    // The matrix editor sends its edits shortly after: the TV's latest is the one to keep.
    current: () => {
      const c = state?.audio?.upmix || u;
      return { layout: c.layout, gainDb: c.gainDb ?? 0, channels: (c.channels || []).map((x) => ({ ...x })) };
    },
    apply: (p) => save({ upmix: { layout: p.layout, preset: 'custom', gainDb: p.gainDb, channels: p.channels.map((x) => ({ ...x })) } }, true),
  });
  if (mine.chips) rows.push(mine.chips);
  if (layout !== 'stereo') rows.push(matrixEditor(u, save), mine.saveRow);
  return section('Surround', ...rows);
}

/** The upmix matrix: per speaker, how much left and right, its delay and its low-pass. */
function matrixEditor(u, save) {
  const names = SPEAKERS[u.layout] || [];
  const channels = (u.channels || []).map((c) => ({ ...c }));
  const send = debounce(() => save({ upmix: { ...u, preset: 'custom', channels } }), 400);
  const num = (i, key, { min, max, step }, title) => {
    const input = el('input.num', { type: 'number', min, max, step, value: channels[i]?.[key] ?? 0, 'aria-label': `${names[i]}: ${title}`, dataset: { k: `m-${i}-${key}` } });
    input.addEventListener('change', () => {
      let v = parseFloat(input.value);
      if (!isFinite(v)) v = 0;
      v = Math.max(min, Math.min(max, v));
      input.value = v;
      channels[i][key] = v;
      send();
    });
    return el('td', input);
  };
  const gain = rangeRow('Output level', 'Lower it if the upmix sounds distorted: centre and surrounds add up.', {
    key: 'gainDb', min: -12, max: 6, step: 0.5, value: u.gainDb ?? 0,
    text: (v) => `${v > 0 ? '+' : v < 0 ? '−' : ''}${Math.abs(v).toFixed(1)} dB`,
    onChange: (v) => save({ upmix: { ...u, channels, gainDb: v } }),
  });
  return el('details.setting-more', { open: !UPMIX_PRESETS.some((p) => p.id === u.preset) },
    el('summary', { dataset: { k: 'matrix' } }, 'Matrix'),
    el('p.setting-note', 'Left and right: how much of each input channel goes to the speaker (negative inverts it). Delay pushes a speaker back in time, which helps surrounds sound like space rather than echo. Low-pass cuts the highs above that frequency (0: none); the subwoofer needs one.'),
    el('div.matrix-wrap',
      el('table.matrix',
        el('thead', el('tr', el('th', 'Speaker'), el('th', 'Left'), el('th', 'Right'), el('th', 'Delay, ms'), el('th', 'Low-pass, Hz'))),
        el('tbody', names.map((n, i) => el('tr',
          el('th', n),
          num(i, 'l', { min: -2, max: 2, step: 0.05 }, 'left'),
          num(i, 'r', { min: -2, max: 2, step: 0.05 }, 'right'),
          num(i, 'delay', { min: 0, max: 50, step: 1 }, 'delay'),
          num(i, 'lowpass', { min: 0, max: 20000, step: 10 }, 'low-pass')))))),
    gain);
}

/** Something other than plain playback is on (lights the bar's button). */
function soundChanged(s) {
  const a = s?.audio;
  return !!a && (Math.abs(a.speed - 1) > 1e-6 || a.semitones !== 0 || !!a.reverb?.enabled || !!a.eq?.enabled || (a.upmix?.layout || 'stereo') !== 'stereo');
}

/* ================================================================ other players */

// Other Lune players on the LAN, found by the TV (service discovery). In the app, a player opens in
// the app itself, in the same mode as this one (TV or touch), with a way back; in a browser, it's
// an ordinary link to that player's page.

function playerUrl(url) {
  if (!SERVED_HERE) return url;
  return url + (TV ? '?tv=1' : '?app=1') + '&remote=1';
}

async function pagePlayers() {
  const list = el('div.players');
  const note = el('p.muted');
  const root = el('div.settings',
    el('h1.page-title', 'Other players'),
    el('p.muted', 'Lune players on this network that accept control from other devices.'),
    list, note);
  const fill = async () => {
    let data;
    try { data = await apiGet('servers', { fresh: true }); } catch { return; }
    const servers = data.servers || [];
    // Keep the remote's place when the list is the same.
    const key = JSON.stringify(servers);
    if (list.dataset.key === key) return;
    list.dataset.key = key;
    list.replaceChildren(...(servers.length ? servers.map((s) => el('div.setting',
      el('div.setting-text',
        el('div.setting-title', s.name),
        el('div.setting-desc', s.url.replace(/^http:\/\//, '').replace(/\/$/, ''))),
      el('a.btn.primary', { href: playerUrl(s.url) }, icon('open', 'sm'), 'Open')))
      : [el('div.error-state', el('span.spinner'), 'Looking for other players…')]));
    note.textContent = SERVED_HERE && !data.announced
      ? 'This device isn’t visible to the others: turn on “Allow control from other devices” in Settings.'
      : '';
  };
  await fill();
  // New players turn up (and old ones go) while the page is open.
  const timer = setInterval(() => { if (!root.isConnected) clearInterval(timer); else fill(); }, 4000);
  return root;
}

// Opened from another player's app (`?remote=1`): a way back to that device's own page.
if (new URLSearchParams(location.search).has('remote')) {
  document.body.appendChild(el('a.remote-back', { href: 'lune://back' }, icon('left', 'sm'), 'Back to this device'));
}

/* ================================================================ settings */

// Two kinds: the TV's own (stored on the TV, sent to every page with the state, so a change made
// on a phone shows on the TV at once) and this device's (kept in this browser). On the TV itself
// both are the TV's, so it shows only the first kind.

const FX_MODE_KEY = 'jt.fxMode';
const FX_CUSTOM_KEY = 'jt.fxCustom';
const BAR_STYLE_KEY = 'jt.barStyle';

/** How the spectrum is drawn (viz.drawSpectrum; AppSettings.BAR_STYLES on the TV). */
const BAR_STYLES = [
  ['bars', 'Bars', 'Frequency bars, mirrored from the middle.'],
  ['peaks', 'Bars & peaks', 'Bars with caps that float down slowly after each peak.'],
  ['curve', 'Curve', 'A smooth, filled curve, like the equalizer’s, moving with the music.'],
  ['waves', 'Waves', 'Three layered curves, each following the music a little more slowly than the one in front.'],
];

/** The full-screen effects that can be switched one by one (AppSettings.FX_KEYS on the TV). */
const EFFECTS = [
  ['drift', 'Background drift', 'The blurred background glides around the screen. Stronger is faster.'],
  ['beat', 'Background flashes with the beat', 'The background brightens on every beat.'],
  ['glow', 'Glow behind the cover', 'A coloured glow that breathes with the bass.'],
  ['pulse', 'Cover pulses with the beat', 'The cover grows a little on every beat.'],
  ['float', 'Floating cover', 'The cover sways gently.'],
  ['bars', 'Spectrum', 'The music’s frequencies along the bottom of the screen, in the style chosen above.'],
  ['smooth', 'Smooth lyrics', 'Words light up as they are sung, with a softer edge the stronger it is, and the lyrics glide to the current line.'],
];

const FX_MODES = [
  ['auto', 'Auto', 'Effects turn off by themselves, the most demanding first, to keep the screen at 30 fps or more.'],
  ['custom', 'Custom', 'You set how strong each effect is: 0 % turns it off, past 100 % is overdrive.'],
];

function readJson(key) {
  try { return JSON.parse(localStorage.getItem(key) || '{}') || {}; } catch { return {}; }
}

/** An effect's stored strength, 0–2 (0–200 %). On/off from earlier versions: 1 / 0; unset: 1. */
function strength(v) {
  if (typeof v === 'boolean') return v ? 1 : 0;
  if (typeof v === 'number' && Number.isFinite(v)) return Math.max(0, Math.min(2, v));
  return 1;
}

/**
 * A strength slider, 0–200 % in 10 % steps: 0 is off, above 100 % is overdrive. The remote's
 * Left/Right step it (see the TV key handler). [onChange] gets 0–2, at most every 250 ms.
 */
function strengthRow(title, desc, value, onChange) {
  const pct = Math.round(value * 100);
  const range = el('input', { type: 'range', min: 0, max: 200, step: 10, value: pct, 'aria-label': title });
  const label = el('span.setting-value');
  const show = () => {
    const v = +range.value;
    label.textContent = v === 0 ? 'Off' : v > 100 ? `${v} % overdrive` : `${v} %`;
    label.classList.toggle('over', v > 100);
    label.classList.toggle('off', v === 0);
    range.style.setProperty('--p', `${v / 2}%`);
  };
  const send = debounce(() => onChange(+range.value / 100), 250);
  range.addEventListener('input', () => { show(); send(); });
  show();
  return el('div.setting.strength',
    el('div.setting-text', el('div.setting-title', title), desc && el('div.setting-desc', desc)),
    el('div.setting-slider', range, label));
}

/**
 * Auto or Custom, and under Custom a strength slider per effect. [store]: where these settings
 * live (the TV's, or this browser's). Custom starts with everything at 100 %.
 */
function effectsSettings(title, store) {
  let mode = store.mode();
  // Earlier versions' fixed levels show as the effects they meant.
  const legacy = ['high', 'medium', 'low', 'off'].includes(mode);
  const levels = {};
  const chosen = legacy ? viz.presetFx(mode) : store.fx();
  for (const [k] of EFFECTS) levels[k] = strength(chosen?.[k]);
  if (legacy) mode = 'custom';

  const list = el('div.setting-effects');
  const fill = () => {
    list.hidden = mode !== 'custom';
    list.replaceChildren(...EFFECTS.map(([k, name, desc]) =>
      strengthRow(name, desc, levels[k], (v) => { levels[k] = v; store.save('custom', { ...levels }); })));
  };
  fill();
  return el('div',
    choiceRow(title, FX_MODES, mode, (v) => {
      mode = v;
      store.save(v, v === 'custom' ? { ...levels } : null);
      fill();
    }),
    store.style && choiceRow('Spectrum style', BAR_STYLES, store.style(), (v) => store.saveStyle(v)),
    list);
}

/** Lyrics timing, −2 s (later) to +2 s (earlier) in 0.1 s steps; the remote's Left/Right step it. */
function lyricsTimingRow(value) {
  const range = el('input', { type: 'range', min: -OFFSET_MAX, max: OFFSET_MAX, step: OFFSET_STEP, value, 'aria-label': 'Lyrics timing' });
  const label = el('span.setting-value');
  const show = () => {
    label.textContent = offsetText(+range.value);
    range.style.setProperty('--p', `${((+range.value + OFFSET_MAX) / (2 * OFFSET_MAX)) * 100}%`);
  };
  const send = debounce(() => saveTvSetting({ lyricsOffset: +range.value }), 250);
  range.addEventListener('input', () => { show(); send(); });
  show();
  return el('div.setting.strength',
    el('div.setting-text',
      el('div.setting-title', 'Lyrics timing'),
      el('div.setting-desc', 'If the words light up after they are sung, move this towards Earlier. The delay depends on the device and what its sound goes through (a TV, a soundbar, Bluetooth).')),
    el('div.setting-slider', range, label));
}

/**
 * The player's name, as other players list it ("Other players"). Empty: the device's own name
 * (AppSettings.deviceNameDefault). Saved with the button or Enter.
 */
function deviceNameRow(s) {
  const fallback = s.deviceNameDefault || 'Lune';
  const input = el('input.text-input', {
    type: 'text', maxLength: 40, value: s.deviceName || '', placeholder: fallback,
    'aria-label': 'Device name', dataset: { k: 'device-name' },
  });
  const save = async () => {
    const name = input.value.trim();
    if (name === (tvSettings().deviceName || '')) return;
    await saveTvSetting({ deviceName: name });
    toast(name ? `Renamed to “${name}”` : `Back to “${fallback}”`);
  };
  input.addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); save(); } });
  const hidden = !s.allowNetwork;
  return el('div.setting',
    el('div.setting-text',
      el('div.setting-title', 'Name'),
      el('div.setting-desc', hidden
        ? `How other Lune players list ${PLAYER}, once “Allow control from other devices” is on. Empty: “${fallback}”.`
        : `How other Lune players on the network list ${PLAYER}. Empty: “${fallback}”.`)),
    el('div.setting-inline', input, el('button.btn', { type: 'button', onclick: save }, 'Save')));
}

function tvSettings() { return state?.settings || {}; }

function saveTvSetting(changes) {
  return apiPost('settings', changes).catch(() => {});
}

/** An on/off row that the remote can reach and toggle with OK. */
function switchRow(title, desc, on, onChange) {
  const btn = el('button.setting-switch', { type: 'button', role: 'switch', 'aria-checked': String(!!on), 'aria-label': title, dataset: { k: 's-' + title } });
  let value = !!on;
  btn.addEventListener('click', () => {
    value = !value;
    btn.setAttribute('aria-checked', String(value));
    onChange(value);
  });
  return el('div.setting',
    el('div.setting-text', el('div.setting-title', title), desc && el('div.setting-desc', desc)),
    btn);
}

/** One of a few choices, as a row of buttons (easier with a remote than a drop-down). */
function choiceRow(title, choices, current, onChange) {
  const desc = el('div.setting-desc');
  const buttons = choices.map(([value, label, hint]) => {
    const b = el('button.chip', { type: 'button', class: value === current ? 'active' : '', 'aria-pressed': String(value === current), dataset: { k: `c-${title}-${value}` } }, label);
    b.addEventListener('click', () => {
      for (const o of buttons) { o.classList.toggle('active', o === b); o.setAttribute('aria-pressed', String(o === b)); }
      desc.textContent = hint;
      onChange(value);
    });
    return b;
  });
  desc.textContent = choices.find(([v]) => v === current)?.[2] || '';
  return el('div.setting.stacked',
    el('div.setting-text', el('div.setting-title', title), desc),
    el('div.setting-choices', buttons));
}

/**
 * The TV and sound system over HDMI-CEC, driven by the player device (HdmiCec): set up once by
 * allowing Lune's debugging key on its screen, then power and volume buttons. Filled in when the
 * player answers; left out where it can't do this at all.
 */
function cecSection() {
  const box = el('section.settings-group', { hidden: true });
  const fill = (c) => {
    if (!c?.supported) { box.hidden = true; return; }
    box.hidden = false;
    box.replaceChildren(el('h2', 'TV & sound system'), ...(c.setUp ? cecControls(c, fill) : [cecSetupRow(fill)]));
  };
  apiGet('cec', { fresh: true }).then(fill).catch(() => {});
  return box;
}

/** Two ways in: the device's own debugging connection, or root (`su`) on a rooted device. */
function cecSetupRow(fill) {
  const buttons = [];
  const setUp = async (method) => {
    for (const b of buttons) b.disabled = true;
    if (!SERVED_HERE) toast(method === 'root' ? `If ${PLAYER} asks to grant root, allow it on its screen` : `Look at ${PLAYER}’s screen and choose Allow`);
    try { fill(await apiPost('cec/setup', { method })); toast('TV control is set up'); } catch { /* toasted */ }
    for (const b of buttons) b.disabled = false;
  };
  buttons.push(
    el('button.btn.primary', { type: 'button', onclick: () => setUp('adb') }, icon('tv', 'sm'), 'Set up'),
    el('button.btn', { type: 'button', onclick: () => setUp('root') }, 'Use root'));
  return el('div.setting',
    el('div.setting-text',
      el('div.setting-title', 'Control the TV and sound system'),
      el('div.setting-desc', `Switch the TV and an HDMI sound system or receiver on and off, and change their volume, over HDMI-CEC. Android only lets Lune do this through ${PLAYER}’s debugging connection: in Developer options turn on USB debugging (and Network or ADB debugging, if listed), press Set up, then choose Allow with “Always allow” on ${PLAYER}’s screen. Anyone on your network could then try to connect to that debugging port too. On a rooted device, Use root instead: no debugging needed, just grant Lune root when asked.`)),
    el('div.setting-choices', buttons));
}

function cecControls(c, fill) {
  const TYPES = { 0: 'TV', 1: 'Recorder', 3: 'Tuner', 4: 'Player', 5: 'Sound system', 6: 'Switch' };
  const devices = (c.devices || []).filter((d) => d.address !== 15);
  const hasAudio = !devices.length || devices.some((d) => d.address === 5 || d.type === 5);
  const send = (path, body, done) => apiPost(path, body).then(() => done && toast(done)).catch(() => {});
  const btn = (label, ic, onclick, aria) => el('button.btn', { type: 'button', onclick, 'aria-label': aria }, ic && icon(ic, 'sm'), label);
  const row = (title, desc, ...buttons) => el('div.setting',
    el('div.setting-text', el('div.setting-title', title), desc && el('div.setting-desc', desc)),
    el('div.setting-choices', buttons));
  const found = devices.length
    ? 'Connected: ' + devices.map((d) => `${d.name || TYPES[d.type] || 'Device'} (${TYPES[d.type] || 'address ' + d.address})`).join(', ') + '.'
    : 'If nothing happens, turn on HDMI-CEC (Anynet+, Bravia Sync, SimpLink…) on the TV and in this device’s settings.';
  return [
    c.error && el('p.setting-note.warn', c.error),
    row('TV', `On also switches the TV to ${PLAYER}. ${found}`,
      btn('On', 'power', () => send('cec/power', { target: 'tv', on: true }, 'TV turning on')),
      btn('Off', null, () => send('cec/power', { target: 'tv', on: false }, 'TV turning off'))),
    hasAudio && row('Sound system', 'A receiver or soundbar on HDMI (ARC).',
      btn('On', 'power', () => send('cec/power', { target: 'audio', on: true }, 'Sound system turning on')),
      btn('Off', null, () => send('cec/power', { target: 'audio', on: false }, 'Sound system turning off'))),
    row('Volume', 'Of whatever plays the sound: the sound system when it is on, else the TV.',
      btn('', 'volumeDown', () => send('cec/volume', { key: 'down' }), 'Volume down'),
      btn('Mute', 'volumeOff', () => send('cec/volume', { key: 'mute' })),
      btn('', 'volume', () => send('cec/volume', { key: 'up' }), 'Volume up')),
    row('Everything', 'Every HDMI device that listens goes to standby.',
      btn('All off', 'power', () => send('cec/power', { target: 'all', on: false }, 'Turning everything off'))),
    row('Disconnect', c.method === 'root'
      ? `Connected with root. Lune stops using it; to lock it out completely, revoke Lune’s root access in the root manager (Magisk, KernelSU…).`
      : `Connected through debugging. Lune forgets its debugging key; to lock it out completely, revoke USB debugging authorisations in ${PLAYER}’s Developer options.`,
      btn('Forget', null, async () => { try { fill(await apiPost('cec/forget')); } catch { /* toasted */ } })),
  ];
}

/* ================================================================ updates (Updater) */

/** The Updates sections on screen, refreshed with every state (download progress and all). */
const updateViews = new Set();

function renderUpdate(u) {
  for (const f of [...updateViews]) f(u);
  // Once per version and browser session: a newer Lune is out.
  if (u?.available && u.latest && !sessionStorage.getItem('jt.updateToast.' + u.latest.version)) {
    sessionStorage.setItem('jt.updateToast.' + u.latest.version, '1');
    toast(`Lune ${u.latest.version} is available: Settings → Updates`);
  }
}

/**
 * This version, a newer one from GitHub, and installing it. Installs on the player device: through
 * its debugging or root connection where TV control is set up, else Android asks on its screen.
 */
function updateSection() {
  const title = el('div.setting-title');
  const desc = el('div.setting-desc');
  const notes = el('a.btn', { target: '_blank', rel: 'noopener', hidden: true }, icon('open', 'sm'), 'What’s new');
  const check = el('button.btn', { type: 'button' }, 'Check now');
  const install = el('button.btn.primary', { type: 'button', hidden: true }, 'Update');
  const busy = (u) => ['checking', 'downloading', 'installing', 'confirm'].includes(u?.state);
  const show = (u) => {
    if (!u) return;
    const l = u.latest;
    title.textContent = `Lune ${u.current}`;
    const v = l?.version || 'the update';
    desc.textContent = {
      checking: 'Checking for updates…',
      downloading: `Downloading ${v}… ${u.progress} %`,
      installing: `Installing ${v}… Lune restarts by itself when it’s done.`,
      confirm: `Confirm the update on ${PLAYER}’s screen (or in its notifications).`,
    }[u.state] || (u.error ? u.error
      : u.available ? `Version ${l.version} is available.`
      : u.checkedAt ? `Up to date. Last checked ${new Date(u.checkedAt).toLocaleString()}.`
      : 'Not checked yet.');
    check.disabled = busy(u);
    install.hidden = !u.available;
    install.disabled = busy(u);
    notes.hidden = !l;
    if (l) notes.href = l.page;
  };
  check.addEventListener('click', async () => {
    check.disabled = true;
    try {
      const u = await apiPost('update/check');
      show(u);
      if (!u.error && !u.available) toast('Lune is up to date');
    } catch { /* toasted */ }
  });
  install.addEventListener('click', async () => {
    install.disabled = true;
    if (!SERVED_HERE) toast(`Updating ${PLAYER}: confirm on its screen if it asks`);
    try { show(await apiPost('update/install')); } catch { /* toasted */ }
  });
  const s = tvSettings();
  const section = el('section.settings-group',
    el('h2', 'Updates'),
    el('div.setting', el('div.setting-text', title, desc), el('div.setting-choices', notes, check, install)),
    switchRow('Check for updates automatically',
      `Every 12 hours ${PLAYER} looks for a new release on GitHub. Nothing is installed until you choose Update.`,
      s.updateCheck !== false, (v) => saveTvSetting({ updateCheck: v })));
  // Dropped once the page has moved on (the section was on screen and no longer is).
  let shown = false;
  const refresh = (u) => {
    if (section.isConnected) shown = true;
    else if (shown) { updateViews.delete(refresh); return; }
    show(u);
  };
  updateViews.add(refresh);
  show(state?.update);
  return section;
}

function pageSettings() {
  const s = tvSettings();
  const a = account;
  const section = (title, ...rows) => el('section.settings-group', el('h2', title), ...rows);

  const accountRow = a.status === 'signedIn'
    ? el('div.setting',
      el('div.setting-text',
        el('div.setting-title', a.name || 'Signed in'),
        el('div.setting-desc', a.email || 'Your YouTube Music account: home, Speed dial and library are yours.')),
      el('button.btn', { type: 'button', onclick: async () => { await signOut(); route(); } }, icon('logout', 'sm'), 'Sign out'))
    : el('div.setting',
      el('div.setting-text',
        el('div.setting-title', 'Not signed in'),
        el('div.setting-desc', 'Sign in with Google for your own home, Speed dial and library.')),
      el('button.btn.primary', { type: 'button', onclick: openSignIn }, icon('artist', 'sm'), 'Sign in'));

  // Only where the server runs (its own screen, on 127.0.0.1): other devices could only ever
  // switch it off, which cuts them off.
  const servedHere = SERVED_HERE;
  // The app on a phone or tablet: the player is this very screen, and not a TV. The TV screen's
  // own settings (its effects, burn-in, measuring) have nothing to apply to; this screen's
  // effects are shown once, with the player's settings.
  const phoneApp = SERVED_HERE && !TV;
  const localEffects = (title) => effectsSettings(title, {
    mode: () => localStorage.getItem(FX_MODE_KEY) || 'auto',
    fx: () => readJson(FX_CUSTOM_KEY),
    save: (mode, fx) => {
      localStorage.setItem(FX_MODE_KEY, mode);
      if (fx) localStorage.setItem(FX_CUSTOM_KEY, JSON.stringify(fx));
      viz.refresh();
    },
    style: () => localStorage.getItem(BAR_STYLE_KEY) || 'bars',
    saveStyle: (v) => { localStorage.setItem(BAR_STYLE_KEY, v); viz.refresh(); },
  });
  const tv = section(cap(PLAYER),
    deviceNameRow(s),
    servedHere && switchRow('Allow control from other devices',
      'Phones and computers on the same network can open Lune and control the music. Off, only this screen can: this device doesn’t accept network connections at all.',
      s.allowNetwork, (v) => {
        // Turned off from another device, that device is about to lose its connection.
        if (!v && !TV) toast('Network control is off: this device disconnects now. Turn it back on from the player device.', true);
        saveTvSetting({ allowNetwork: v });
      }),
    switchRow('Start when the device turns on', `Phones can control music right after ${PLAYER} starts up, without opening the app first.`,
      s.autostart, (v) => saveTvSetting({ autostart: v })),
    phoneApp ? localEffects('Full-screen effects') : effectsSettings(SERVED_HERE ? 'Full-screen effects' : 'Full-screen effects on the player device', {
      mode: () => s.tvEffects || 'auto',
      fx: () => s.tvFx || {},
      save: (mode, fx) => saveTvSetting(fx ? { tvEffects: mode, tvFx: fx } : { tvEffects: mode }),
      style: () => s.tvBarStyle || 'bars',
      saveStyle: (v) => saveTvSetting({ tvBarStyle: v }),
    }),
    !phoneApp && switchRow('Move the background against burn-in', 'Every so often the full-screen background shifts a little, so nothing stays put on an OLED screen.',
      s.tvBurnIn !== false, (v) => saveTvSetting({ tvBurnIn: v })),
    lyricsTimingRow(s.lyricsOffset ?? LYRICS_OFFSET_DEFAULT),
    !phoneApp && el('div.setting',
      el('div.setting-text',
        el('div.setting-title', `Measure ${PLAYER} again`),
        el('div.setting-desc', viz.levelText(true))),
      el('button.btn', { type: 'button', onclick: () => { saveTvSetting({ fxReset: true }); toast(`${cap(PLAYER)} will measure again next time the full screen opens`); } }, 'Measure again')));

  const mediaControls = phoneControls.supported && switchRow('Media controls in notifications',
    'Play, pause and skip from this device’s notification shade and lock screen. Plays an inaudible sound to qualify, which pauses other music apps here.',
    phoneControls.enabled, (v) => phoneControls.setEnabled(v));
  // A browser controlling a player elsewhere: its own screen's settings.
  const device = !TV && (phoneApp
    ? mediaControls && section('This screen', mediaControls)
    : section('This device', localEffects('Full-screen effects here'), mediaControls));

  const sound = section('Sound',
    el('div.setting',
      el('div.setting-text',
        el('div.setting-title', 'Tempo, pitch, reverb & surround'),
        el('div.setting-desc', 'Presets like Slowed + reverb or Concert hall, and stereo upmixed to 5.1 or 7.1.')),
      el('a.btn', { href: '#/sound' }, icon('tune', 'sm'), 'Open')));

  // SponsorBlock: segments its users marked, skipped as the song plays on the player device.
  const skipping = section('Skipping',
    switchRow('Skip non-music parts',
      'Talking, skits and other parts of music videos that aren’t the song, as marked by SponsorBlock’s users.',
      s.skipNonMusic !== false, (v) => saveTvSetting({ skipNonMusic: v })),
    switchRow('Skip sponsored parts',
      'Sponsor reads, self-promotion and “subscribe” reminders. SponsorBlock is asked in a private way: it never learns which video plays.',
      s.skipSponsored !== false, (v) => saveTvSetting({ skipSponsored: v })));

  // (Phones have no sidebar, where "Other players" also is.) Only in the app: a browser already
  // is on one player's page, and opening another one is just its address.
  const players = IN_APP && section('Network',
    el('div.setting',
      el('div.setting-text',
        el('div.setting-title', 'Other players'),
        el('div.setting-desc', 'Lune players on this network: open one to control its music from here.')),
      el('a.btn', { href: '#/players' }, icon('cast', 'sm'), 'Show')));

  return el('div.settings',
    el('h1.page-title', 'Settings'),
    section('Account', accountRow),
    sound,
    skipping,
    players,
    tv,
    cecSection(),
    device,
    updateSection());
}

/* ================================================================ boot */

for (const n of $$('[data-icon]')) n.replaceWith(icon(n.dataset.icon));
renderWhere(null);
// Phones: the queue and the full-screen player each cover the whole page. A tab-bar page puts
// that page back on top; Queue shows the queue, also from the full-screen player.
$('#tab-queue').addEventListener('click', () => {
  if (!npOpen || SIDE_BY_SIDE.matches) return toggleQueue();
  closeNowPlaying();
  if (!queueOpen) toggleQueue();
  renderBar();
});
for (const a of $$('#tabbar a')) {
  a.addEventListener('click', () => {
    closeNowPlaying();
    if (queueOpen) toggleQueue();
  });
}

// Limusic-style shortcuts: Space play/pause, N/P next/previous, Q queue, / or Ctrl+K search.
document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); go('#/search'); return; }
  const active = document.activeElement;
  const typing = active && /^(INPUT|TEXTAREA)$/.test(active.tagName) && active.type !== 'range';
  if (typing || e.ctrlKey || e.metaKey || e.altKey) return;
  if (e.key === ' ' && !/^(BUTTON|A)$/.test(active?.tagName)) { e.preventDefault(); cmd.toggle(); }
  else if (e.key === 'n' || e.key === 'N') cmd.next();
  else if (e.key === 'p' || e.key === 'P') cmd.prev();
  else if (e.key === 'q' || e.key === 'Q') toggleQueue();
  else if (e.key === '/') { e.preventDefault(); go('#/search'); }
});

route();
pollLoop();
requestAnimationFrame(frame);
