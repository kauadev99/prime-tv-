import { initializeApp } from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js';
import {
  getAuth,
  GoogleAuthProvider,
  onAuthStateChanged,
  signInWithPopup,
  signOut,
} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  getFirestore,
  limit,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
} from 'https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js';

const firebaseConfig = {
  apiKey: 'AIzaSyAHn26a_oXITEM3_PP8V-zHf_x-tfMF3tA',
  projectId: 'gen-lang-client-0398403703',
  appId: '1:184900539903:android:d0f0ba764131aae503c3ca',
};

const DATABASE_ID = 'ai-studio-android-primetv-d4938da4-cdbc-4416-a0a1-9649dc94c3d1';

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app, DATABASE_ID);
const provider = new GoogleAuthProvider();

let allPartners = [];
let allLogs = [];
let unsubPartners = null;
let unsubLogs = null;

const el = (id) => document.getElementById(id);

el('btnSignIn').addEventListener('click', () => signInWithPopup(auth, provider));
el('btnSignOut').addEventListener('click', () => signOut(auth));

el('searchInput').addEventListener('input', renderPartners);
el('apiFilter').addEventListener('change', renderPartners);

el('btnNewPartner').addEventListener('click', () => openDialog(null));
el('btnCancelDialog').addEventListener('click', () => el('partnerDialog').close());

el('fieldCode').addEventListener('input', (e) => {
  e.target.value = e.target.value.replace(/[^0-9]/g, '').slice(0, 12);
});

el('btnGenCode').addEventListener('click', () => {
  const used = new Set(allPartners.map((p) => p.partnerCode));
  let code = '';
  for (let i = 0; i < 50; i++) {
    const candidate = String(Math.floor(100000 + Math.random() * 900000));
    if (!used.has(candidate)) {
      code = candidate;
      break;
    }
  }
  el('fieldCode').value = code || String(Date.now()).slice(-6);
});

el('fieldApiType').addEventListener('change', () => {
  const defaults = {
    XTREAM_CODES: ['/player_api.php', 'QUERY_PARAMS'],
    SIGMA: ['/api/v1/auth/login', 'BEARER_TOKEN'],
    M3U: ['/get.php', 'PLAYLIST_QUERY'],
    M3U8: ['/playlist.m3u8', 'PLAYLIST_QUERY'],
    STALKER_MIDDLEWARE: ['/stalker_portal/server/load.php', 'MAC_HANDSHAKE'],
    MINISTRA_TV: ['/stalker_portal/server/load.php', 'MAC_HANDSHAKE'],
    MAG_PORTAL: ['/portal.php', 'MAC_HANDSHAKE'],
    CUSTOM_REST: ['/api', 'BEARER_TOKEN'],
    PROPRIETARY: ['/api/partner', 'HEADER_API_KEY'],
  };
  const chosen = defaults[el('fieldApiType').value];
  if (chosen) {
    el('fieldPath').value = chosen[0];
    el('fieldAuthMethod').value = chosen[1];
  }
  renderDynamicFields({});
});

el('fieldReqTech').addEventListener('change', (e) => {
  el('secretFields').classList.toggle('hidden', !e.target.checked);
});

el('partnerForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  el('formError').classList.add('hidden');
  try {
    await savePartner();
    el('partnerDialog').close();
  } catch (err) {
    el('formError').textContent = err.message || 'Erro ao salvar parceiro.';
    el('formError').classList.remove('hidden');
  }
});

onAuthStateChanged(auth, (user) => {
  if (unsubPartners) { unsubPartners(); unsubPartners = null; }
  if (unsubLogs) { unsubLogs(); unsubLogs = null; }

  if (!user) {
    el('btnSignIn').classList.remove('hidden');
    el('userChip').classList.add('hidden');
    el('gateNotice').classList.remove('hidden');
    el('adminApp').classList.add('hidden');
    return;
  }

  el('btnSignIn').classList.add('hidden');
  el('userChip').classList.remove('hidden');
  el('userEmail').textContent = user.email || user.uid;
  el('gateNotice').classList.add('hidden');
  el('adminApp').classList.remove('hidden');
  el('adminError').classList.add('hidden');

  unsubPartners = onSnapshot(
    collection(db, 'partners'),
    (snap) => {
      el('adminError').classList.add('hidden');
      allPartners = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      updateKpis();
      renderPartners();
    },
    (err) => {
      el('adminError').textContent = `Acesso restrito ou erro ao carregar parceiros: ${err.message}`;
      el('adminError').classList.remove('hidden');
    },
  );

  unsubLogs = onSnapshot(
    query(collection(db, 'auth_logs'), orderBy('createdAt', 'desc'), limit(50)),
    (snap) => {
      allLogs = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      updateKpis();
      renderLogs();
    },
    (err) => {
      el('adminError').textContent = `Erro ao monitorar logs administrativos: ${err.message}`;
      el('adminError').classList.remove('hidden');
    },
  );
});

function updateKpis() {
  el('kpiTotal').textContent = String(allPartners.length);
  el('kpiActive').textContent = String(allPartners.filter((p) => p.status === 'ACTIVE').length);
  el('kpiInactive').textContent = String(allPartners.filter((p) => p.status === 'INACTIVE').length);
  const ok = allLogs.filter((l) => l.outcome === 'SUCCESS' || l.outcome === 'TEST_PASS').length;
  const fail = allLogs.length - ok;
  el('kpiAuth').textContent = `${ok} / ${fail}`;
}

function renderDynamicFields(cfg) {
  const container = el('dynamicFields');
  container.replaceChildren();
  const api = el('fieldApiType').value;

  const addInput = (key, labelText, placeholder = '') => {
    const lbl = document.createElement('label');
    lbl.textContent = labelText;
    const inp = document.createElement('input');
    inp.dataset.cfgKey = key;
    inp.value = cfg[key] || '';
    inp.placeholder = placeholder;
    lbl.appendChild(inp);
    container.appendChild(lbl);
  };

  if (api === 'SIGMA') {
    addInput('sigmaMode', 'Modo Sigma (standard ou xtream_bridge)', 'standard');
    addInput('sigmaServerId', 'Sigma Server ID (X-Sigma-Server-Id)', '');
    addInput('authEndpoint', 'Endpoint Auth Sigma', '/api/v1/auth/login');
    addInput('liveEndpoint', 'Endpoint Canais Sigma', '/api/v1/channels');
    addInput('vodEndpoint', 'Endpoint Filmes Sigma', '/api/v1/movies');
    addInput('seriesEndpoint', 'Endpoint Séries Sigma', '/api/v1/series');
    addInput('epgEndpoint', 'Endpoint EPG Sigma', '/api/v1/channels/{channelId}/epg');
  } else if (api === 'M3U' || api === 'M3U8') {
    addInput('playlistUrlTemplate', 'URL Template ({username}, {password})', 'https://cdn.exemplo.com/get.php?username={username}&password={password}');
  } else if (api === 'STALKER_MIDDLEWARE' || api === 'MINISTRA_TV' || api === 'MAG_PORTAL') {
    addInput('stalkerMacPrefix', 'Prefixo MAC STB', '00:1A:79:');
  } else if (api === 'CUSTOM_REST' || api === 'PROPRIETARY') {
    addInput('httpMethod', 'Método HTTP (POST ou GET)', 'POST');
    addInput('authEndpoint', 'Endpoint de Autenticação', '/api/auth');
    addInput('liveEndpoint', 'Endpoint de Canais', '/api/live');
    addInput('vodEndpoint', 'Endpoint de Filmes', '/api/movies');
    addInput('seriesEndpoint', 'Endpoint de Séries', '/api/series');
    addInput('epgEndpoint', 'Endpoint EPG', '/api/epg');
    addInput('mappingStreamUrl', 'Campo JSON URL Stream', 'stream_url');
  }
}

async function openDialog(partner) {
  el('formError').classList.add('hidden');
  el('fieldId').value = partner ? partner.id : '';
  el('dialogTitle').textContent = partner ? 'Editar Parceiro IPTV' : 'Cadastrar Parceiro IPTV';
  el('fieldCode').value = partner ? partner.partnerCode : '';
  el('fieldPartnerName').value = partner ? partner.partnerName : '';
  el('fieldTradeName').value = partner ? partner.tradeName : '';
  el('fieldApiType').value = partner ? partner.apiType : 'XTREAM_CODES';
  el('fieldAuthMethod').value = partner ? partner.authMethod : 'QUERY_PARAMS';
  el('fieldHost').value = partner ? partner.serverHost : '';
  el('fieldPort').value = partner ? String(partner.port ?? 443) : '443';
  el('fieldPath').value = partner ? partner.apiPath : '/player_api.php';
  el('fieldStatus').value = partner ? partner.status : 'TESTING';
  el('fieldReqTech').checked = Boolean(partner && partner.requiresTechnicalAuth);
  el('secretFields').classList.toggle('hidden', !el('fieldReqTech').checked);
  el('fieldTechUser').value = '';
  el('fieldTechPass').value = '';
  el('fieldTechToken').value = '';

  renderDynamicFields((partner && partner.customConfig) || {});

  if (partner && partner.requiresTechnicalAuth) {
    const secSnap = await getDoc(doc(db, 'partner_secrets', partner.id));
    if (secSnap.exists()) {
      const s = secSnap.data();
      el('fieldTechUser').value = s.technicalUsername || '';
      el('fieldTechPass').value = s.technicalPassword || '';
      el('fieldTechToken').value = s.authToken || '';
    }
  }
  el('partnerDialog').showModal();
}

async function savePartner() {
  const id = el('fieldId').value.trim();
  const code = el('fieldCode').value.replace(/[^0-9]/g, '');
  if (code.length < 4 || code.length > 12) {
    throw new Error('Código de parceria deve conter de 4 a 12 dígitos.');
  }
  const partnerName = el('fieldPartnerName').value.trim();
  const tradeName = el('fieldTradeName').value.trim();
  if (partnerName.length < 2 || partnerName.length > 120 || tradeName.length < 2 || tradeName.length > 120) {
    throw new Error('Nome do parceiro e nome comercial devem ter entre 2 e 120 caracteres.');
  }
  const dup = allPartners.find((p) => p.partnerCode === code && p.id !== id);
  if (dup) {
    throw new Error(`Código ${code} já está em uso por ${dup.tradeName}.`);
  }
  const remoteDupSnap = await getDocs(query(collection(db, 'partners'), where('partnerCode', '==', code), limit(2)));
  if (remoteDupSnap.docs.some((d) => d.id !== id)) {
    throw new Error(`Código ${code} já está cadastrado no Firebase por outro fornecedor.`);
  }
  const host = el('fieldHost').value.trim();
  if (!host.startsWith('https://')) {
    throw new Error('O servidor deve começar com https://');
  }
  const rawPort = el('fieldPort').value.trim();
  const port = rawPort === '' ? 443 : Number.parseInt(rawPort, 10);
  if (!Number.isInteger(port) || port < 0 || port > 65535) {
    throw new Error('Porta deve ser um número inteiro entre 0 e 65535.');
  }

  const customConfig = {};
  el('dynamicFields').querySelectorAll('input[data-cfg-key]').forEach((inp) => {
    if (inp.value.trim()) customConfig[inp.dataset.cfgKey] = inp.value.trim();
  });

  const apiType = el('fieldApiType').value;
  const panelMap = {
    XTREAM_CODES: 'XTREAM_PANEL',
    SIGMA: 'SIGMA_PANEL',
    M3U: 'M3U_PLAYLIST',
    M3U8: 'M3U_PLAYLIST',
    STALKER_MIDDLEWARE: 'STALKER_PORTAL',
    MINISTRA_TV: 'MINISTRA_PLATFORM',
    MAG_PORTAL: 'MAG_PORTAL',
    CUSTOM_REST: 'CUSTOM_REST',
    PROPRIETARY: 'PROPRIETARY_API',
  };

  const baseData = {
    partnerCode: code,
    partnerName,
    tradeName,
    panelType: panelMap[apiType] || 'CUSTOM_REST',
    apiType,
    serverHost: host,
    port,
    apiPath: el('fieldPath').value.trim(),
    authMethod: el('fieldAuthMethod').value,
    requiresTechnicalAuth: el('fieldReqTech').checked,
    status: el('fieldStatus').value,
    customConfig,
    updatedAt: serverTimestamp(),
  };

  const targetRef = id ? doc(db, 'partners', id) : doc(collection(db, 'partners'));
  if (id) {
    await updateDoc(targetRef, baseData);
  } else {
    await setDoc(targetRef, { ...baseData, createdAt: serverTimestamp() });
  }

  const techUser = el('fieldTechUser').value.trim();
  const techPass = el('fieldTechPass').value.trim();
  const techTok = el('fieldTechToken').value.trim();
  if (techUser || techPass || techTok) {
    const secRef = doc(db, 'partner_secrets', targetRef.id);
    const existing = await getDoc(secRef);
    const secretPayload = {
      technicalUsername: techUser,
      technicalPassword: techPass,
      authToken: techTok,
      updatedAt: serverTimestamp(),
    };
    if (existing.exists()) {
      await updateDoc(secRef, secretPayload);
    } else {
      await setDoc(secRef, { partnerId: targetRef.id, ...secretPayload, createdAt: serverTimestamp() });
    }
  }
}

function renderPartners() {
  const q = el('searchInput').value.trim().toLowerCase();
  const apiF = el('apiFilter').value;
  const list = allPartners.filter((p) => {
    const mq = !q ||
      (p.partnerCode || '').includes(q) ||
      (p.partnerName || '').toLowerCase().includes(q) ||
      (p.tradeName || '').toLowerCase().includes(q) ||
      (p.serverHost || '').toLowerCase().includes(q);
    const ma = !apiF || p.apiType === apiF;
    return mq && ma;
  });

  const container = el('partnersList');
  container.replaceChildren();
  if (list.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'card';
    empty.textContent = 'Nenhum parceiro encontrado.';
    container.appendChild(empty);
    return;
  }

  list.forEach((p) => {
    const card = document.createElement('div');
    card.className = 'card partner-card';

    const head = document.createElement('div');
    head.className = 'partner-head';

    const titleWrap = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = p.tradeName || p.partnerName;
    const sub = document.createElement('div');
    sub.style.color = '#a0a6b5';
    sub.style.fontSize = '0.85rem';
    sub.textContent = `${p.apiType} • ${p.serverHost}`;
    titleWrap.append(title, sub);

    const st = document.createElement('span');
    st.className = `status-pill status-${p.status}`;
    st.textContent = p.status;
    head.append(titleWrap, st);

    const codePill = document.createElement('span');
    codePill.className = 'code-pill';
    codePill.textContent = `Código ${p.partnerCode}`;

    const actions = document.createElement('div');
    actions.className = 'card-actions';

    const btnEdit = document.createElement('button');
    btnEdit.className = 'btn btn-outline';
    btnEdit.textContent = 'Editar';
    btnEdit.onclick = () => openDialog(p);

    const btnToggle = document.createElement('button');
    btnToggle.className = 'btn btn-outline';
    btnToggle.textContent = p.status === 'ACTIVE' ? 'Desativar' : 'Ativar';
    btnToggle.onclick = () =>
      updateDoc(doc(db, 'partners', p.id), {
        status: p.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE',
        updatedAt: serverTimestamp(),
      });

    const btnTest = document.createElement('button');
    btnTest.className = 'btn btn-outline';
    btnTest.textContent = 'Testar HTTPS';
    btnTest.onclick = async () => {
      try {
        const parsed = new URL(p.serverHost);
        const portSuffix = p.port && p.port !== 443 && p.port !== 0 ? `:${p.port}` : '';
        const target = `${parsed.origin.replace(/:\d+$/, '')}${portSuffix}${p.apiPath || ''}`;
        const ctrl = new AbortController();
        const timer = setTimeout(() => ctrl.abort(), 7000);
        const resp = await fetch(target, { method: 'HEAD', signal: ctrl.signal });
        clearTimeout(timer);
        await updateDoc(doc(db, 'partners', p.id), {
          lastTestStatus: `HTTP ${resp.status}`,
          lastTestMessage: `Teste Web Admin em ${target} -> HTTP ${resp.status}`,
          updatedAt: serverTimestamp(),
        });
        alert(`Servidor respondeu HTTP ${resp.status} em ${target}`);
      } catch (e) {
        alert(`Teste via navegador bloqueado por CORS ou rede indisponível (${e.message}). Use o botão Testar no App Android para diagnóstico completo sem restrição CORS.`);
      }
    };

    const btnDel = document.createElement('button');
    btnDel.className = 'btn btn-danger';
    btnDel.textContent = 'Excluir';
    btnDel.onclick = async () => {
      if (confirm(`Remover parceiro ${p.tradeName} (${p.partnerCode})?`)) {
        await deleteDoc(doc(db, 'partners', p.id));
        await deleteDoc(doc(db, 'partner_secrets', p.id)).catch(() => {});
      }
    };

    actions.append(btnEdit, btnTest, btnToggle, btnDel);
    card.append(head, codePill, actions);
    container.appendChild(card);
  });
}

function renderLogs() {
  const container = el('logsList');
  container.replaceChildren();
  if (allLogs.length === 0) {
    const p = document.createElement('p');
    p.style.color = '#a0a6b5';
    p.textContent = 'Sem logs de autenticação até o momento.';
    container.appendChild(p);
    return;
  }
  allLogs.forEach((l) => {
    const row = document.createElement('div');
    row.className = 'log-row';
    const left = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = `${l.partnerName} (${l.partnerCode}) — ${l.outcome}`;
    const desc = document.createElement('div');
    desc.style.color = '#a0a6b5';
    desc.style.fontSize = '0.85rem';
    desc.textContent = l.diagnosticSummary;
    left.append(title, desc);

    const right = document.createElement('span');
    right.style.color = '#f5c518';
    right.style.fontFamily = 'monospace';
    right.textContent = `${l.apiType} • ${l.latencyMs}ms`;
    row.append(left, right);
    container.appendChild(row);
  });
}
