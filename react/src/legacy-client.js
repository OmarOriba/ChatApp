(() => {
  'use strict';

  const $ = (selector) => document.querySelector(selector);
  const appShell = $('.app-shell');
  const authDialog = $('#authDialog');
  const authForm = $('#authForm');
  const authError = $('#authError');
  const conversationList = $('#conversationList');
  const messageList = $('#messageList');
  const activeChat = $('#activeChat');
  const emptyState = $('#emptyState');
  const socketUrl = `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/chat`;
  const CONTACTS_KEY = 'whatup.contacts.v1';
  const GROUPS_KEY = 'whatup.groups.v1';
  const SEQUENCE_PREFIX = 'whatup.lastSeq.';
  // Laila 61-6901 (Member 2): settings for reliability (ack timeout, retries) and the protocol switch.
  const TRANSPORT_KEY = 'whatup.transport';   // 'ws' (protocol 1) or 'http' (protocol 2: REST + SSE)
  const OUTBOX_PREFIX = 'whatup.outbox.';     // unacknowledged messages survive a page refresh
  const ACK_TIMEOUT_MS = 4000;                // no ack within this time -> resend the SAME id
  const MAX_ATTEMPTS = 6;                     // then mark the message as failed (tap to retry)
  const TRANSPORT_LABEL = { ws: 'WebSocket', http: 'HTTP + SSE' };

  let transport = localStorage.getItem(TRANSPORT_KEY) === 'http' ? 'http' : 'ws';
  let eventSource = null;
  let sseRetryTimer = null;
  const outbox = new Map();                   // id -> { payload, attempts, timer, lastSentAt, failed }
  const latency = { ws: [], http: [] };       // round-trip times (send -> ack) in ms, per protocol

  let username = '';
  let password = '';
  let socket = null;
  let authMode = 'login';
  let authenticated = false;
  let reconnectTimer = null;
  let reconnectDelay = 900;
  let activeConversation = null;
  let toastTimer = null;
  let listsOwner = '';                        // account whose contacts/groups are loaded right now
  const contacts = new Set();
  const groups = new Set();
  const messagesByConversation = new Map();
  const seenMessageIds = new Set();
  const messageById = new Map();
  const receiptRank = { sent: 0, delivered: 1, read: 2 };
  const receiptStates = new Map();
  const unread = new Map();

  function readList(key) {
    try { const value = JSON.parse(localStorage.getItem(key) || '[]'); return Array.isArray(value) ? value : []; }
    catch { return []; }
  }
  // Laila 61-6901 (Member 2): each account has its own saved conversation list, so signing in as someone
  // else in the same browser never shows the previous account's chats.
  function saveLists() {
    if (!listsOwner) return;
    localStorage.setItem(`${CONTACTS_KEY}.${listsOwner}`, JSON.stringify([...contacts]));
    localStorage.setItem(`${GROUPS_KEY}.${listsOwner}`, JSON.stringify([...groups]));
  }
  function clearAccountState() {
    listsOwner = '';
    contacts.clear(); groups.clear(); unread.clear();
    messagesByConversation.clear(); seenMessageIds.clear(); messageById.clear(); receiptStates.clear();
  }
  function loadLists() {
    if (listsOwner === username) return;      // a reconnect of the same account keeps its state
    clearAccountState();
    listsOwner = username;
    // No list saved for this account yet: sync its full history once to rebuild the list.
    if (localStorage.getItem(`${CONTACTS_KEY}.${username}`) === null) localStorage.removeItem(SEQUENCE_PREFIX + username);
    for (const name of readList(`${CONTACTS_KEY}.${username}`)) contacts.add(name);
    for (const name of readList(`${GROUPS_KEY}.${username}`)) groups.add(name);
    saveLists();
  }
  function initials(name) { return (name || '?').replace(/^group:/, '').split(/[_\s-]+/).filter(Boolean).slice(0, 2).map(part => part[0]).join('').toUpperCase() || '?'; }
  function displayName(key) { return key.startsWith('group:') ? key.slice(6) : key; }
  function createMessageId() {
    return globalThis.crypto?.randomUUID
      ? globalThis.crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2)}-${Math.random().toString(36).slice(2)}`;
  }
  function timeLabel(timestamp) {
    const date = new Date(Number(timestamp) || Date.now());
    return date.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  }
  function lastSeq() { return Number(localStorage.getItem(SEQUENCE_PREFIX + username) || 0); }
  /** True when the current protocol can carry a chat message right now. */
  function isConnected() {
    if (!authenticated) return false;
    if (transport === 'ws') return Boolean(socket && socket.readyState === WebSocket.OPEN);
    return Boolean(eventSource && eventSource.readyState === EventSource.OPEN);
  }

  // ---------------------------------------------------------------- outbox: no loss, no duplicates
  // Every chat message gets a UUID once, when the user presses Send. It stays in the outbox until
  // the server acknowledges that id. A missing ack means "resend the same id"; the server stores an
  // id only once, so a resend can never create a duplicate.
  // Laila 61-6901 (Member 2): saves unconfirmed messages in the browser so a refresh does not lose them.
  function saveOutbox() {
    if (!username) return;
    const entries = [...outbox.values()].map(entry => entry.payload);
    if (entries.length) localStorage.setItem(OUTBOX_PREFIX + username, JSON.stringify(entries));
    else localStorage.removeItem(OUTBOX_PREFIX + username);
  }
  // Laila 61-6901 (Member 2): loads this account's unconfirmed messages again after login.
  function restoreOutbox() {
    for (const payload of readList(OUTBOX_PREFIX + username)) {
      if (!payload || !payload.id || outbox.has(payload.id)) continue;
      outbox.set(payload.id, { payload, attempts: 0, timer: null, lastSentAt: 0, failed: false });
      receiveMessage({ ...payload, from: username, localState: 'pending' });
    }
  }
  // Laila 61-6901 (Member 2): sends a message and starts the 4 s timer; no ack means resend with the same ID.
  function transmit(id) {
    const entry = outbox.get(id);
    if (!entry || entry.failed) return;
    clearTimeout(entry.timer);
    if (!isConnected()) return;               // flushOutbox() sends it again after reconnecting
    if (entry.attempts >= MAX_ATTEMPTS) { markFailed(id); return; }
    entry.attempts += 1;
    entry.lastSentAt = performance.now();
    entry.timer = setTimeout(() => transmit(id), ACK_TIMEOUT_MS);
    if (transport === 'ws') socket.send(JSON.stringify(entry.payload));
    else postOverHttp(entry);
  }
  // Laila 61-6901 (Member 2): sends everything still waiting after we reconnect.
  function flushOutbox() {
    for (const [id, entry] of outbox) {
      if (entry.failed) continue;
      entry.attempts = 0;
      transmit(id);
    }
  }
  // Laila 61-6901 (Member 2): gives up after 6 tries and shows the red mark.
  function markFailed(id) {
    const entry = outbox.get(id);
    if (entry) { entry.failed = true; clearTimeout(entry.timer); }
    const message = messageById.get(id);
    if (message) message.localState = 'failed';
    renderMessages(); renderConversations();
    toast('A message could not be delivered. Tap it to try again.');
  }
  // Laila 61-6901 (Member 2): tapping a failed message sends it again with the same ID.
  function retryMessage(id) {
    const entry = outbox.get(id);
    if (!entry) return;
    entry.failed = false; entry.attempts = 0;
    const message = messageById.get(id);
    if (message) message.localState = 'pending';
    renderMessages();
    transmit(id);
  }
  /** Laila 61-6901 (Member 2): ack from either protocol: {id, seq}. Clears the outbox entry and records the round-trip time. */
  function handleAck(id, seq) {
    const entry = outbox.get(id);
    if (entry) {
      clearTimeout(entry.timer);
      if (entry.lastSentAt) recordLatency(performance.now() - entry.lastSentAt);
      outbox.delete(id);
      saveOutbox();
    }
    const message = messageById.get(id);
    if (message) {
      message.localState = null;
      if (seq != null && message.seq == null) message.seq = seq;
      sortConversation(conversationFor(message));
      if (activeConversation === conversationFor(message)) renderMessages();
    }
    setMessageReceipt(id, 'sent');
    saveSequence(seq);
  }

  // ---------------------------------------------------------------- protocol 2: HTTP REST + SSE
  // Laila 61-6901 (Member 2): protocol 2 sending: HTTP POST, and the response is the ack.
  async function postOverHttp(entry) {
    const controller = new AbortController();
    const abort = setTimeout(() => controller.abort(), ACK_TIMEOUT_MS - 250);
    try {
      const response = await fetch('/api/messages', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ ...entry.payload, from: username }),
        signal: controller.signal,
      });
      if (response.status === 400) { markFailed(entry.payload.id); return; }
      if (!response.ok) return;               // the ack timer resends it
      const ack = await response.json();      // the HTTP response IS the ack: {type, id, seq}
      handleAck(ack.id, ack.seq);
    } catch { /* timeout or network error: the ack timer resends the same id */ }
    finally { clearTimeout(abort); }
  }
  function stopSse() {
    clearTimeout(sseRetryTimer);
    if (eventSource) { const source = eventSource; eventSource = null; source.close(); }
  }
  // Laila 61-6901 (Member 2): protocol 2 receiving: one open SSE stream from the server.
  function startSse() {
    stopSse();
    // ?after= replays what we missed on the first connect; on automatic reconnects the browser
    // sends Last-Event-ID (the last seq it saw) and the server replays from there.
    const source = new EventSource(`/api/stream?user=${encodeURIComponent(username)}&after=${lastSeq()}`);
    eventSource = source;
    source.addEventListener('open', () => {
      if (eventSource !== source) return;
      setConnection('online', `Connected · ${TRANSPORT_LABEL.http}`);
      flushOutbox();
    });
    source.addEventListener('chat', event => {
      if (eventSource !== source) return;
      try { receiveMessage(JSON.parse(event.data)); }
      catch { toast('Received a message the app could not read.'); }
    });
    source.addEventListener('error', () => {
      if (eventSource !== source) return;
      setConnection('offline', 'Reconnecting…');
      // EventSource retries by itself while CONNECTING; if it gave up, start a fresh stream.
      if (source.readyState === EventSource.CLOSED) sseRetryTimer = setTimeout(startSse, 1500);
    });
  }

  // ---------------------------------------------------------------- protocol switch + latency
  // Laila 61-6901 (Member 2): stores each round-trip time (send to ack) for the current protocol.
  function recordLatency(ms) {
    const samples = latency[transport];
    samples.push(ms);
    if (samples.length > 500) samples.shift();
    renderLatency(ms);
  }
  // Laila 61-6901 (Member 2): calculates average, min, p95 and max latency.
  function summarize(samples) {
    if (!samples.length) return null;
    const sorted = [...samples].sort((a, b) => a - b);
    const avg = samples.reduce((sum, value) => sum + value, 0) / samples.length;
    const p95 = sorted[Math.min(sorted.length - 1, Math.ceil(sorted.length * 0.95) - 1)];
    return { n: samples.length, avg: Math.round(avg), min: Math.round(sorted[0]), p95: Math.round(p95), max: Math.round(sorted.at(-1)) };
  }
  function renderLatency(last) {
    const label = $('#latencyLabel');
    if (!label) return;
    const stats = summarize(latency[transport]);
    label.textContent = stats ? `RTT ${Math.round(last ?? stats.avg)} ms · avg ${stats.avg} ms` : 'RTT –';
    const describe = mode => { const s = summarize(latency[mode]); return s ? `${TRANSPORT_LABEL[mode]}: avg ${s.avg} ms, p95 ${s.p95} ms, min ${s.min}, max ${s.max} (n=${s.n})` : `${TRANSPORT_LABEL[mode]}: no samples yet`; };
    label.title = `Round-trip time from Send to the server's ack\n${describe('ws')}\n${describe('http')}`;
  }
  // Laila 61-6901 (Member 2): for the report, type whatupLatency() in the browser console to copy the numbers.
  globalThis.whatupLatency = () => ({ ws: summarize(latency.ws), http: summarize(latency.http) });

  function updateTransportUi() {
    document.querySelectorAll('[data-transport]').forEach(button => {
      const selected = button.dataset.transport === transport;
      button.classList.toggle('selected', selected);
      button.setAttribute('aria-pressed', String(selected));
    });
    renderLatency();
  }
  // Laila 61-6901 (Member 2): switches between WebSocket and HTTP + SSE, keeping pending messages.
  function switchTransport(mode) {
    if (mode === transport || !TRANSPORT_LABEL[mode]) return;
    transport = mode;
    localStorage.setItem(TRANSPORT_KEY, mode);
    updateTransportUi();
    if (!username || !password) return;
    // Tear down the old door, then log in again. Pending messages stay in the outbox and are
    // resent with the same ids over the new protocol.
    stopSse();
    if (socket) { const old = socket; socket = null; if (old.readyState < WebSocket.CLOSING) old.close(1000, 'Switching protocol'); }
    authenticated = false;
    for (const entry of outbox.values()) clearTimeout(entry.timer);
    connect();
    toast(`Now chatting over ${TRANSPORT_LABEL[mode]}.`);
  }

  function safeSend(payload) {
    if (transport !== 'ws') return false;     // control messages (join, sync, receipt) are WebSocket-only
    if (!socket || socket.readyState !== WebSocket.OPEN || !authenticated) {
      toast('You’re offline. Your message wasn’t sent yet.');
      return false;
    }
    socket.send(JSON.stringify(payload));
    return true;
  }
  function toast(message) {
    const node = $('#toast');
    node.textContent = message;
    node.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => node.classList.remove('show'), 2800);
  }
  function setConnection(state, label) {
    const dot = $('.status-dot');
    dot.classList.toggle('online', state === 'online');
    $('#connectionLabel').textContent = label;
    $('#chatSubtitle').textContent = state === 'online' ? (activeConversation?.startsWith('group:') ? 'Group conversation · synced' : 'Online · messages stay in sync') : 'Reconnecting to your conversations…';
  }
  function saveSequence(seq) {
    if (seq == null || !username) return;
    const key = SEQUENCE_PREFIX + username;
    const previous = Number(localStorage.getItem(key) || 0);
    if (Number(seq) > previous) localStorage.setItem(key, String(seq));
  }
  function ensureConversation(key) {
    if (key.startsWith('group:')) groups.add(key.slice(6)); else if (key !== username) contacts.add(key);
    saveLists();
    renderConversations();
  }
  function conversationFor(message) {
    const from = (message.from || '').toLowerCase();
    const to = (message.to || '').toLowerCase();
    if (to.startsWith('group:')) return to;
    return from === username ? to : from;
  }
  function setMessageReceipt(id, status) {
    if (!Object.hasOwn(receiptRank, status)) return;
    const message = messageById.get(id);
    if (!message) return;
    const current = receiptStates.get(id) || message.deliveryStatus || 'sent';
    if (receiptRank[status] <= (receiptRank[current] || 0)) return;
    receiptStates.set(id, status);
    message.deliveryStatus = status;
    const key = conversationFor(message);
    if (activeConversation === key) renderMessages();
    renderConversations();
  }
  function sendReceipt(message, status) {
    if (!socket || socket.readyState !== WebSocket.OPEN || !authenticated
        || !message.id || !message.to || message.to.startsWith('group:')
        || !message.from || message.to.toLowerCase() !== username || message.from.toLowerCase() === username) return;
    const current = message.deliveryStatus || 'sent';
    if ((receiptRank[status] || 0) <= (receiptRank[current] || 0)) return;
    socket.send(JSON.stringify({ type: 'receipt', id: message.id, text: status }));
    message.deliveryStatus = status;
  }
  function markConversationRead(key) {
    if (document.visibilityState !== 'visible') return;
    for (const message of messagesByConversation.get(key) || []) sendReceipt(message, 'read');
  }
  /** Order by server seq; messages still waiting for their ack (no seq yet) go last, by time. */
  function sortConversation(key) {
    const list = messagesByConversation.get(key);
    if (!list) return;
    const order = m => (m.seq == null ? Number.MAX_SAFE_INTEGER : Number(m.seq));
    list.sort((a, b) => order(a) - order(b) || Number(a.time || 0) - Number(b.time || 0));
  }
  function receiveMessage(message) {
    if (!message || !message.id) return;
    if (seenMessageIds.has(message.id)) {
      // Already shown (duplicate delivery, or the echo of our own optimistic message): never draw it
      // twice, but keep the server's seq so the conversation stays in order.
      const known = messageById.get(message.id);
      if (known && known.seq == null && message.seq != null) {
        known.seq = message.seq;
        sortConversation(conversationFor(known));
        if (activeConversation === conversationFor(known)) renderMessages();
      }
      saveSequence(message.seq);
      return;
    }
    seenMessageIds.add(message.id);
    saveSequence(message.seq);
    const key = conversationFor(message);
    if (!key || key === username) return;
    const list = messagesByConversation.get(key) || [];
    list.push(message);
    const knownReceipt = receiptStates.get(message.id);
    if ((receiptRank[knownReceipt] || 0) > (receiptRank[message.deliveryStatus] || 0)) message.deliveryStatus = knownReceipt;
    else if (message.deliveryStatus && Object.hasOwn(receiptRank, message.deliveryStatus)) receiptStates.set(message.id, message.deliveryStatus);
    messageById.set(message.id, message);
    messagesByConversation.set(key, list);
    sortConversation(key);
    ensureConversation(key);
    if (!message.to?.startsWith('group:') && message.to?.toLowerCase() === username
        && message.from?.toLowerCase() !== username) {
      sendReceipt(message, activeConversation === key && document.visibilityState === 'visible' ? 'read' : 'delivered');
    }
    if (activeConversation === key) renderMessages();
    else if ((message.from || '').toLowerCase() !== username) unread.set(key, (unread.get(key) || 0) + 1);
    renderConversations();
  }
  function processSocketMessage(message) {
    if (message.type === 'error') {
      if (!authenticated) {
        authError.textContent = message.text || 'Could not sign in. Check your username and password.';
        $('#authSubmit').disabled = false;
        // Keep the form open for another try and do not reconnect bad credentials forever.
        password = '';
        if (socket && socket.readyState < WebSocket.CLOSING) socket.close(1008, 'Login rejected');
      } else toast(message.text || 'Something went wrong.');
      return;
    }
    if (message.type === 'ack' && message.text === 'login ok') {
      authenticated = true;
      reconnectDelay = 900;
      authDialog.close();
      $('#authSubmit').disabled = false;
      $('#selfName').textContent = username;
      $('#selfAvatar').textContent = initials(username);
      $('#selfAvatar').setAttribute('aria-label', `Your avatar: ${username}`);
      updateProfileAction();
      loadLists();
      restoreOutbox();
      if (transport === 'http') {
        // Credentials are checked once at the WebSocket login door; then the chat moves to HTTP:
        // REST POSTs to send, one Server-Sent Events stream to receive.
        const loginSocket = socket; socket = null;
        loginSocket.close(1000, 'Continuing over HTTP');
        setConnection('connecting', 'Opening HTTP stream…');
        startSse();
        renderConversations();
        return;
      }
      setConnection('online', `Connected · ${TRANSPORT_LABEL.ws}`);
      // Membership is in-memory on the server, so restore saved groups before requesting history.
      for (const group of groups) safeSend({ type: 'join', to: `group:${group}` });
      const lastSeq = Number(localStorage.getItem(SEQUENCE_PREFIX + username) || 0);
      safeSend({ type: 'sync', seq: lastSeq });
      flushOutbox();
      renderConversations();
      return;
    }
    if (message.type === 'groupList') {
      let serverGroups = [];
      try { serverGroups = JSON.parse(message.text || '[]'); } catch { serverGroups = []; }
      for (const group of serverGroups) if (typeof group === 'string' && group) groups.add(group);
      saveLists();
      for (const group of groups) safeSend({ type: 'join', to: `group:${group}` });
      safeSend({ type: 'sync', seq: Number(localStorage.getItem(SEQUENCE_PREFIX + username) || 0) });
      renderConversations();
      return;
    }
    if (message.type === 'groupInvite' && message.text) {
      groups.add(message.text); saveLists(); renderConversations();
      safeSend({ type: 'join', to: `group:${message.text}` });
      safeSend({ type: 'sync', seq: Number(localStorage.getItem(SEQUENCE_PREFIX + username) || 0) });
      toast(`You were added to “${message.text}”.`);
      return;
    }
    if (message.type === 'groupRemoved' && message.to) {
      const group = message.to.replace(/^group:/i, '').toLowerCase();
      groups.delete(group); saveLists();
      if (activeConversation === `group:${group}`) { activeConversation = null; activeChat.classList.add('hidden'); emptyState.classList.remove('hidden'); appShell.classList.remove('chat-open'); }
      renderConversations(); toast(`You left “${group}”.`); return;
    }
    if (message.type === 'history') { saveSequence(message.seq); return; }
    if (message.type === 'ack' && message.id) { handleAck(message.id, message.seq); return; }
    if (message.type === 'receipt' && message.id) { setMessageReceipt(message.id, message.text); return; }
    if (message.type === 'chat') receiveMessage(message);
  }
  function connect() {
    clearTimeout(reconnectTimer);
    if (!username || !password) return;
    authenticated = false;
    setConnection('connecting', 'Connecting…');
    const currentSocket = new WebSocket(socketUrl);
    socket = currentSocket;
    currentSocket.addEventListener('open', () => {
      if (socket !== currentSocket) return;
      currentSocket.send(JSON.stringify({ type: 'login', from: username, password }));
    });
    currentSocket.addEventListener('message', event => {
      if (socket !== currentSocket) return;
      try { processSocketMessage(JSON.parse(event.data)); }
      catch { toast('Received a message the app could not read.'); }
    });
    currentSocket.addEventListener('close', () => {
      if (socket !== currentSocket) return;
      authenticated = false;
      setConnection('offline', 'Reconnecting…');
      if (password) {
        reconnectTimer = setTimeout(connect, reconnectDelay);
        reconnectDelay = Math.min(reconnectDelay * 1.7, 12000);
      }
    });
    currentSocket.addEventListener('error', () => { if (socket === currentSocket) setConnection('offline', 'Connection problem'); });
  }
  function openConversation(key) {
    activeConversation = key;
    unread.delete(key);
    emptyState.classList.add('hidden');
    activeChat.classList.remove('hidden');
    $('#chatTitle').textContent = displayName(key);
    $('#chatAvatar').textContent = initials(key);
    $('#chatSubtitle').textContent = key.startsWith('group:') ? 'Group conversation · synced' : 'Messages stay in sync';
    appShell.classList.add('chat-open');
    renderConversations();
    renderMessages();
    markConversationRead(key);
    $('#messageInput').focus();
    if (key.startsWith('group:')) {
      if (transport === 'ws') safeSend({ type: 'join', to: key });
      else toast('Group chat runs over WebSocket. Switch the protocol to WebSocket to message this group.');
    }
  }
  function renderConversations() {
    const query = $('#searchInput').value.trim().toLowerCase();
    const keys = [...groups].map(group => `group:${group}`).concat([...contacts].filter(contact => contact !== username));
    const filtered = keys.filter(key => displayName(key).toLowerCase().includes(query));
    conversationList.replaceChildren();
    if (!filtered.length) {
      const hint = document.createElement('div');
      hint.className = 'system-note';
      hint.textContent = query ? 'No matching conversations.' : 'Your conversations will show up here.';
      conversationList.append(hint);
      return;
    }
    for (const key of filtered) {
      const row = document.createElement('button');
      row.type = 'button';
      row.className = `conversation-row${activeConversation === key ? ' selected' : ''}`;
      row.setAttribute('aria-label', `Open ${displayName(key)} conversation`);
      const avatar = document.createElement('span'); avatar.className = 'avatar'; avatar.textContent = key.startsWith('group:') ? '✳' : initials(key);
      const copy = document.createElement('span'); copy.className = 'conversation-copy';
      const title = document.createElement('strong'); title.textContent = displayName(key);
      const latest = (messagesByConversation.get(key) || []).at(-1);
      const preview = document.createElement('span'); preview.textContent = latest ? latest.text : (key.startsWith('group:') ? 'Tap to join this group' : 'Start a conversation');
      copy.append(title, preview);
      const meta = document.createElement('span'); meta.className = 'conversation-meta';
      if (latest) { const time = document.createElement('span'); time.textContent = timeLabel(latest.time); meta.append(time); }
      const count = unread.get(key) || 0;
      if (count) { const badge = document.createElement('span'); badge.className = 'unread-pill'; badge.textContent = count > 9 ? '9+' : String(count); meta.append(badge); }
      row.append(avatar, copy, meta);
      row.addEventListener('click', () => openConversation(key));
      conversationList.append(row);
    }
  }
  function renderMessages() {
    messageList.replaceChildren();
    if (!activeConversation) return;
    const list = messagesByConversation.get(activeConversation) || [];
    if (!list.length) {
      const empty = document.createElement('div'); empty.className = 'system-note';
      empty.textContent = activeConversation.startsWith('group:') ? 'You’re in. Say hello to the group!' : `Say hello to ${displayName(activeConversation)} to get things started.`;
      messageList.append(empty); return;
    }
    for (const message of list) {
      const mine = (message.from || '').toLowerCase() === username;
      const row = document.createElement('article'); row.className = `message-row${mine ? ' mine' : ''}`;
      const avatar = document.createElement('span'); avatar.className = 'message-avatar'; avatar.textContent = initials(message.from);
      const content = document.createElement('div'); content.className = 'message-content';
      if (!mine) { const author = document.createElement('span'); author.className = 'message-author'; author.textContent = message.from || 'Someone'; content.append(author); }
      const bubble = document.createElement('div'); bubble.className = 'message-bubble'; bubble.textContent = message.text || '';
      const time = document.createElement('time'); time.className = 'message-time'; time.textContent = timeLabel(message.time);
      if (mine && message.localState) {
        // Not acknowledged yet: a clock while the outbox keeps resending, a red mark if it gave up.
        const failed = message.localState === 'failed';
        const state = document.createElement('span');
        state.className = `receipt-ticks ${failed ? 'failed' : 'pending'}`;
        state.textContent = failed ? '!' : '◷';
        state.title = failed ? 'Not delivered. Tap the message to try again.' : 'Sending…';
        state.setAttribute('aria-label', state.title);
        time.append(' ', state);
        if (failed) {
          bubble.classList.add('failed');
          bubble.tabIndex = 0;
          bubble.setAttribute('role', 'button');
          bubble.addEventListener('click', () => retryMessage(message.id));
          bubble.addEventListener('keydown', event => { if (event.key === 'Enter') retryMessage(message.id); });
        }
      } else if (mine && !activeConversation.startsWith('group:')) {
        const status = receiptRank[message.deliveryStatus] == null ? 'sent' : message.deliveryStatus;
        const ticks = document.createElement('span');
        ticks.className = `receipt-ticks${status === 'read' ? ' read' : ''}`;
        ticks.textContent = status === 'sent' ? '✓' : '✓✓';
        ticks.title = status === 'read' ? 'Read' : status === 'delivered' ? 'Delivered' : 'Sent';
        ticks.setAttribute('aria-label', ticks.title);
        time.append(' ', ticks);
      }
      content.append(bubble, time); row.append(avatar, content); messageList.append(row);
    }
    messageList.scrollTop = messageList.scrollHeight;
  }
  function dialogOpen(dialog) { if (typeof dialog.showModal === 'function') dialog.showModal(); else dialog.setAttribute('open', ''); }
  function closeDialog(id) { const dialog = document.getElementById(id); if (dialog.close) dialog.close(); else dialog.removeAttribute('open'); }
  function showAuth(mode = 'login') {
    authMode = mode;
    authError.textContent = '';
    $('#authSubmit').disabled = false;
    $('#usernameInput').value = localStorage.getItem('whatup.username') || '';
    $('#passwordInput').value = '';
    updateAuthMode();
    dialogOpen(authDialog);
    setTimeout(() => $('#usernameInput').focus(), 40);
  }
  function updateAuthMode() {
    const registering = authMode === 'register';
    $('#authTitle').textContent = registering ? 'A fresh start, together.' : 'Let’s get you connected.';
    $('#authDescription').textContent = registering ? 'Make your WhatUp! account and say your first hello.' : 'Sign in to pick up right where your conversations left off.';
    $('#authSubmit').firstChild.textContent = registering ? 'Create account ' : 'Sign in ';
    document.querySelectorAll('.auth-tab').forEach(tab => {
      const selected = tab.dataset.mode === authMode;
      tab.classList.toggle('selected', selected);
      tab.setAttribute('aria-selected', String(selected));
    });
    $('#passwordInput').autocomplete = registering ? 'new-password' : 'current-password';
  }
  // Laila 61-6901 (Member 2): creates the message ID once, adds it to the outbox, then sends it.
  function sendChat(text) {
    if (!activeConversation || !text.trim()) return;
    if (transport === 'http' && activeConversation.startsWith('group:')) {
      toast('Group chat runs over WebSocket. Switch the protocol to WebSocket to message this group.');
      return;
    }
    // The id is made ONCE here; every resend reuses it, so the server and receivers can drop repeats.
    const payload = { type: 'chat', id: createMessageId(), to: activeConversation, text: text.trim(), time: Date.now() };
    outbox.set(payload.id, { payload, attempts: 0, timer: null, lastSentAt: 0, failed: false });
    saveOutbox();
    receiveMessage({ ...payload, from: username, localState: 'pending' });   // show it right away
    $('#messageInput').value = '';
    if (isConnected()) transmit(payload.id);
    else toast('You’re offline. Your message will send when you reconnect.');
  }
  function logout() {
    clearTimeout(reconnectTimer);
    password = '';
    authenticated = false;
    if (socket && socket.readyState < WebSocket.CLOSING) socket.close(1000, 'User signed out');
    socket = null;
    stopSse();
    for (const entry of outbox.values()) clearTimeout(entry.timer);
    outbox.clear();   // the saved copy stays in localStorage and is resent at the next sign-in
    username = '';
    activeConversation = null;
    clearAccountState();
    $('#selfName').textContent = 'Welcome';
    $('#selfAvatar').textContent = '?';
    updateProfileAction();
    setConnection('offline', 'Sign in to connect');
    appShell.classList.remove('chat-open');
    activeChat.classList.add('hidden'); emptyState.classList.remove('hidden');
    renderConversations();
    toast('You’re signed out. See you soon!');
  }

  function updateProfileAction() {
    const button = $('#logoutButton');
    const signedIn = Boolean(username && password);
    button.textContent = signedIn ? 'Sign out' : 'Sign in';
    button.title = signedIn ? 'Sign out' : 'Sign in';
    button.setAttribute('aria-label', button.title);
  }

  $('#addContactButton').addEventListener('click', () => dialogOpen($('#contactDialog')));
  $('#emptyStartButton').addEventListener('click', () => dialogOpen($('#contactDialog')));
  $('#newGroupButton').addEventListener('click', () => dialogOpen($('#groupDialog')));
  $('#authClose').addEventListener('click', () => { if (authenticated) closeDialog('authDialog'); });
  document.querySelectorAll('[data-close]').forEach(button => button.addEventListener('click', () => closeDialog(button.dataset.close)));
  document.querySelectorAll('.auth-tab').forEach(button => button.addEventListener('click', () => { authMode = button.dataset.mode; authError.textContent = ''; updateAuthMode(); }));
  $('#searchInput').addEventListener('input', renderConversations);
  $('#logoutButton').addEventListener('click', () => username && password ? logout() : showAuth('login'));
  $('#contactForm').addEventListener('submit', event => {
    event.preventDefault();
    const name = $('#contactInput').value.trim().toLowerCase();
    if (name === username) { toast('That’s you! Choose a friend instead.'); return; }
    contacts.add(name); saveLists(); renderConversations(); closeDialog('contactDialog'); event.currentTarget.reset(); openConversation(name);
  });
  $('#groupForm').addEventListener('submit', event => {
    event.preventDefault();
    const name = $('#groupInput').value.trim().replace(/^group:/i, '').toLowerCase();
    if (!name) return;
    groups.add(name); saveLists(); renderConversations(); closeDialog('groupDialog'); event.currentTarget.reset(); openConversation(`group:${name}`);
    toast(`You joined “${name}”. Friends can join using the same group name.`);
  });
  authForm.addEventListener('submit', async event => {
    event.preventDefault();
    const requestedUsername = $('#usernameInput').value.trim();
    const requestedPassword = $('#passwordInput').value;
    authError.textContent = '';
    $('#authSubmit').disabled = true;
    if (authMode === 'register') {
      try {
        const response = await fetch('/api/users', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: requestedUsername, password: requestedPassword }) });
        if (!response.ok) {
          const detail = await response.json().catch(() => ({}));
          throw new Error(detail.detail || detail.message || (response.status === 409 ? 'That username is already taken.' : 'Could not create your account. Check the details and try again.'));
        }
      } catch (error) { authError.textContent = error.message || 'Could not reach the server. Check your connection.'; $('#authSubmit').disabled = false; return; }
    }
    username = requestedUsername.toLowerCase();
    password = requestedPassword;
    localStorage.setItem('whatup.username', username);
    $('#selfName').textContent = username;
    $('#selfAvatar').textContent = initials(username);
    setConnection('connecting', 'Connecting…');
    connect();
  });
  $('#messageForm').addEventListener('submit', event => { event.preventDefault(); sendChat($('#messageInput').value); });
  $('#emojiButton').addEventListener('click', () => { const input = $('#messageInput'); input.value += '👋'; input.focus(); });
  $('#chatInfoButton').addEventListener('click', () => {
    if (!activeConversation?.startsWith('group:')) { toast('Direct messages are sent to this username.'); return; }
    const menu = $('#groupMenu'); menu.classList.toggle('hidden');
    $('#chatInfoButton').setAttribute('aria-expanded', String(!menu.classList.contains('hidden')));
  });
  $('#invitePeopleButton').addEventListener('click', () => { $('#groupMenu').classList.add('hidden'); $('#chatInfoButton').setAttribute('aria-expanded', 'false'); dialogOpen($('#inviteDialog')); });
  $('#leaveGroupButton').addEventListener('click', () => {
    if (!activeConversation?.startsWith('group:')) return;
    const group = activeConversation.slice(6);
    if (safeSend({ type: 'leave', to: activeConversation })) {
      groups.delete(group); saveLists(); activeConversation = null;
      activeChat.classList.add('hidden'); emptyState.classList.remove('hidden'); appShell.classList.remove('chat-open');
      $('#groupMenu').classList.add('hidden'); renderConversations(); toast(`You left “${group}”.`);
    }
  });
  $('#inviteForm').addEventListener('submit', event => {
    event.preventDefault();
    if (!activeConversation?.startsWith('group:')) return;
    const names = [...new Set($('#inviteInput').value.split(',').map(name => name.trim().toLowerCase()).filter(Boolean))];
    if (!names.length || names.some(name => !/^[a-z0-9_]{3,32}$/.test(name))) { toast('Use valid usernames (3–32 letters, numbers or underscores).'); return; }
    for (const name of names) safeSend({ type: 'invite', to: activeConversation, text: name });
    closeDialog('inviteDialog'); event.currentTarget.reset();
  });
  document.querySelectorAll('[data-transport]').forEach(button => button.addEventListener('click', () => switchTransport(button.dataset.transport)));
  $('#backToChat').addEventListener('click', () => appShell.classList.add('chat-open'));
  $('#chatBackButton').addEventListener('click', () => appShell.classList.remove('chat-open'));
  authDialog.addEventListener('cancel', event => { if (!authenticated) event.preventDefault(); });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible' && activeConversation) markConversationRead(activeConversation);
  });
  renderConversations();
  updateProfileAction();
  updateTransportUi();
  if (!('WebSocket' in window)) { toast('This browser does not support real-time chat.'); return; }
  showAuth('login');
})();
