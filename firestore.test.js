const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require('@firebase/rules-unit-testing');
const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || 'demo-no-project';
const ADMIN_UID = 'admin_uid_001';
const ADMIN_EMAIL = 'carvalhocauan71@gmail.com';
const ALICE_UID = 'alice_uid_123';
const BOB_UID = 'bob_uid_456';

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync('./firestore.rules', 'utf8');
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function adminContext(verified = true) {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: verified,
  });
}

test('Unauthenticated user cannot bulk list, read secrets/logs/users, or write any collection', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection('partners').get());
  await assertFails(unauthDb.collection('partners').where('status', '==', 'ACTIVE').get());
  await assertFails(unauthDb.collection('partners').where('status', '==', 'ACTIVE').limit(5).get());
  await assertFails(unauthDb.collection('partners').doc('p1').get());
  await assertFails(unauthDb.collection('partner_secrets').doc('p1').get());
  await assertFails(unauthDb.collection('auth_logs').get());
  await assertFails(unauthDb.collection('users').doc(ALICE_UID).collection('favorites').get());
  await assertFails(
    unauthDb.collection('partners').doc('p1').set({
      partnerCode: '123456',
      partnerName: 'Unauth Partner',
      tradeName: 'Unauth',
      panelType: 'XTREAM_PANEL',
      apiType: 'XTREAM_CODES',
      serverHost: 'https://example.com',
      port: 443,
      apiPath: '/player_api.php',
      authMethod: 'QUERY_PARAMS',
      requiresTechnicalAuth: false,
      status: 'ACTIVE',
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    }),
  );
});

test('Bootstrapped admin can create, update, and delete partners (including SIGMA) and secrets; unverified email is denied', async () => {
  const adminDb = adminContext(true).firestore();
  const spoofDb = adminContext(false).firestore();
  const now = new Date(Date.now() - 5000);

  const validSigmaPartner = {
    partnerCode: '123456',
    partnerName: 'Sigma Streaming Ltda',
    tradeName: 'Sigma Play',
    panelType: 'SIGMA_PANEL',
    apiType: 'SIGMA',
    serverHost: 'https://sigma.partner-example.com',
    port: 443,
    apiPath: '/api/v1',
    authMethod: 'BEARER_TOKEN',
    requiresTechnicalAuth: true,
    status: 'ACTIVE',
    customConfig: {
      sigmaMode: 'standard',
      sigmaServerId: 'srv-01',
    },
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(spoofDb.collection('partners').doc('p_sigma').set(validSigmaPartner));
  await assertSucceeds(adminDb.collection('partners').doc('p_sigma').set(validSigmaPartner));

  await assertSucceeds(
    adminDb.collection('partner_secrets').doc('p_sigma').set({
      partnerId: 'p_sigma',
      authToken: 'secret-sigma-token',
      createdAt: now,
      updatedAt: now,
    }),
  );

  // Partial update preserves createdAt
  await assertSucceeds(
    adminDb.collection('partners').doc('p_sigma').update({
      lastTestStatus: 'Autenticação funcionando',
      lastTestMessage: 'Sigma validado',
      updatedAt: new Date(Date.now() - 1000),
    }),
  );

  // Reject immutable createdAt tamper
  await assertFails(
    adminDb.collection('partners').doc('p_sigma').update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    }),
  );

  // Reject storing @DocumentId 'id' inside document
  await assertFails(
    adminDb.collection('partners').doc('p_bad').set({
      id: 'p_bad',
      ...validSigmaPartner,
      partnerCode: '789012',
    }),
  );

  await assertSucceeds(adminDb.collection('partners').doc('p_sigma').delete());
});

test('Client lookup query succeeds only on ACTIVE partners and denies partner_secrets and admin writes', async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('partners').doc('p_active').set({
      partnerCode: '123456',
      partnerName: 'Parceiro A',
      tradeName: 'Parceiro A',
      panelType: 'XTREAM_PANEL',
      apiType: 'XTREAM_CODES',
      serverHost: 'https://panel-a.example.com',
      port: 443,
      apiPath: '/player_api.php',
      authMethod: 'QUERY_PARAMS',
      requiresTechnicalAuth: false,
      status: 'ACTIVE',
      createdAt: now,
      updatedAt: now,
    });
    await db.collection('partners').doc('p_inactive').set({
      partnerCode: '654321',
      partnerName: 'Parceiro Inativo',
      tradeName: 'Parceiro Inativo',
      panelType: 'SIGMA_PANEL',
      apiType: 'SIGMA',
      serverHost: 'https://panel-b.example.com',
      port: 443,
      apiPath: '/api/v1',
      authMethod: 'BEARER_TOKEN',
      requiresTechnicalAuth: true,
      status: 'INACTIVE',
      createdAt: now,
      updatedAt: now,
    });
    await db.collection('partner_secrets').doc('p_inactive').set({
      partnerId: 'p_inactive',
      authToken: 'top-secret',
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Exact PartnerRepository.findActivePartnerByCode query
  await assertSucceeds(
    aliceDb.collection('partners')
      .where('partnerCode', '==', '123456')
      .where('status', '==', 'ACTIVE')
      .limit(1)
      .get(),
  );

  // Cannot read INACTIVE partner, bulk-list ACTIVE partners without limit(1), read partner_secrets, or write partner
  await assertFails(aliceDb.collection('partners').doc('p_inactive').get());
  await assertFails(aliceDb.collection('partners').get());
  await assertFails(aliceDb.collection('partners').where('status', '==', 'ACTIVE').get());
  await assertFails(aliceDb.collection('partners').where('status', '==', 'ACTIVE').limit(5).get());
  await assertFails(aliceDb.collection('partner_secrets').doc('p_inactive').get());
  await assertFails(aliceDb.collection('partners').doc('p_active').update({ status: 'INACTIVE' }));

  // Unauthenticated client (no Google Sign-In) can look up single ACTIVE partner by partnerCode + limit(1)
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const activeLookup = await assertSucceeds(
    unauthDb.collection('partners')
      .where('partnerCode', '==', '123456')
      .where('status', '==', 'ACTIVE')
      .limit(1)
      .get(),
  );
  if (activeLookup.size !== 1) {
    throw new Error(`Expected 1 active partner, got ${activeLookup.size}`);
  }
  await assertFails(
    unauthDb.collection('partners')
      .where('partnerCode', '==', '654321')
      .limit(1)
      .get(),
  );
  await assertFails(unauthDb.collection('partners').doc('p_active').get());
  await assertFails(unauthDb.collection('partner_secrets').doc('p_inactive').get());
});

test('Multi-partner isolation: Partner A cannot read Partner B secrets, inactive docs, or mutate Partner B', async () => {
  const PARTNER_A_UID = 'partner_a_owner';
  const PARTNER_B_UID = 'partner_b_owner';
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection('partners').doc('partner_a').set({
      partnerCode: '111111',
      partnerName: 'Fornecedor A',
      tradeName: 'TV A',
      panelType: 'XTREAM_PANEL',
      apiType: 'XTREAM_CODES',
      serverHost: 'https://a.example.com',
      port: 443,
      apiPath: '/player_api.php',
      authMethod: 'QUERY_PARAMS',
      requiresTechnicalAuth: true,
      status: 'ACTIVE',
      ownerUid: PARTNER_A_UID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection('partners').doc('partner_b').set({
      partnerCode: '222222',
      partnerName: 'Fornecedor B',
      tradeName: 'TV B',
      panelType: 'SIGMA_PANEL',
      apiType: 'SIGMA',
      serverHost: 'https://b.example.com',
      port: 443,
      apiPath: '/api/v1/auth/login',
      authMethod: 'BEARER_TOKEN',
      requiresTechnicalAuth: true,
      status: 'TESTING',
      ownerUid: PARTNER_B_UID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection('partner_secrets').doc('partner_b').set({
      partnerId: 'partner_b',
      authToken: 'secret-partner-b-token',
      createdAt: now,
      updatedAt: now,
    });
  });

  const partnerADb = testEnv.authenticatedContext(PARTNER_A_UID).firestore();
  await assertSucceeds(partnerADb.collection('partners').where('ownerUid', '==', PARTNER_A_UID).get());
  await assertFails(partnerADb.collection('partners').doc('partner_b').get());
  await assertFails(partnerADb.collection('partners').where('ownerUid', '==', PARTNER_B_UID).get());
  await assertFails(partnerADb.collection('partners').doc('partner_b').update({ tradeName: 'Hijacked' }));
  await assertFails(partnerADb.collection('partners').doc('partner_b').delete());
  await assertFails(partnerADb.collection('partner_secrets').doc('partner_b').get());
  await assertFails(partnerADb.collection('partner_secrets').doc('partner_a').get());
});

test('Auth logs allow owner creation only and prevent tampering', async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = adminContext(true).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection('auth_logs').doc('log_1').set({
      userId: ALICE_UID,
      partnerId: 'p_active',
      partnerCode: '123456',
      partnerName: 'Parceiro A',
      apiType: 'XTREAM_CODES',
      outcome: 'SUCCESS',
      diagnosticSummary: 'Cliente autenticado',
      latencyMs: 145,
      createdAt: now,
    }),
  );

  // Cannot spoof another userId
  await assertFails(
    aliceDb.collection('auth_logs').doc('log_spoof').set({
      userId: BOB_UID,
      partnerId: 'p_active',
      partnerCode: '123456',
      partnerName: 'Parceiro A',
      apiType: 'XTREAM_CODES',
      outcome: 'SUCCESS',
      diagnosticSummary: 'Spoof',
      latencyMs: 10,
      createdAt: now,
    }),
  );

  // Client cannot update or list all logs
  await assertFails(aliceDb.collection('auth_logs').doc('log_1').update({ outcome: 'TEST_PASS', diagnosticSummary: 'edited' }));
  await assertFails(bobDb.collection('auth_logs').get());
  await assertSucceeds(adminDb.collection('auth_logs').orderBy('createdAt', 'desc').limit(80).get());
});

test('User-scoped favorites, watch_history, and settings enforce owner isolation and valid fields', async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 4000);

  const favRef = aliceDb.collection('users').doc(ALICE_UID).collection('favorites').doc('123456_1001_LIVE_ch1');
  await assertSucceeds(
    favRef.set({
      userId: ALICE_UID,
      partnerCode: '123456',
      accountNumber: '1001',
      contentId: 'ch1',
      contentType: 'LIVE',
      title: 'Canal HD',
      streamUrl: 'https://cdn.example.com/live/ch1.m3u8',
      createdAt: now,
      updatedAt: now,
    }),
  );

  const histRef = aliceDb.collection('users').doc(ALICE_UID).collection('watch_history').doc('123456_1001_MOVIE_m1');
  await assertSucceeds(
    histRef.set({
      userId: ALICE_UID,
      partnerCode: '123456',
      accountNumber: '1001',
      contentId: 'm1',
      contentType: 'MOVIE',
      title: 'Filme Teste',
      seasonNumber: 0,
      episodeNumber: 0,
      positionMs: 12000,
      durationMs: 5400000,
      createdAt: now,
      updatedAt: now,
    }),
  );
  await assertSucceeds(
    histRef.update({
      title: 'Filme Teste',
      subtitle: '',
      posterUrl: '',
      streamUrl: 'https://cdn.example.com/movie/m1.mp4',
      seriesId: '',
      seasonNumber: 0,
      episodeNumber: 0,
      positionMs: 36000,
      durationMs: 5400000,
      updatedAt: new Date(Date.now() - 1000),
    }),
  );

  const setRef = aliceDb.collection('users').doc(ALICE_UID).collection('settings').doc('preferences');
  await assertSucceeds(
    setRef.set({
      userId: ALICE_UID,
      autoReconnect: true,
      subtitlesEnabled: true,
      preferredAudioLang: 'pt',
      preferredSubtitleLang: 'pt',
      createdAt: now,
      updatedAt: now,
    }),
  );

  // Reject future timestamp tamper
  await assertFails(
    aliceDb.collection('users').doc(ALICE_UID).collection('settings').doc('bad_ts').set({
      userId: ALICE_UID,
      autoReconnect: true,
      subtitlesEnabled: true,
      preferredAudioLang: 'pt',
      preferredSubtitleLang: 'pt',
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    }),
  );

  // Cross-user isolation
  await assertFails(bobDb.collection('users').doc(ALICE_UID).collection('favorites').get());
  await assertFails(bobDb.collection('users').doc(ALICE_UID).collection('watch_history').get());
  await assertFails(bobDb.collection('users').doc(ALICE_UID).collection('settings').doc('preferences').get());
});
