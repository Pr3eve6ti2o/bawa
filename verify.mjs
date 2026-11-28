// Lane 3 verify driver — hero wallet-switcher fix, live preview loop.
// Usage: node verify.mjs <mode>   modes: d=vault+watch-EF (owner state),
//   c=watch-EF+BTC (no vault), g=loading capture, f=partial forcing,
//   d6=second-EVM-add probe (toast check).
// 0 Sol, 0 external models. Disposable test wallets only; no crypto moved.
// Serves the FIXED code from the vite dev server on loud-stone.
import { createRequire } from 'node:module';
import fs from 'node:fs';

const require = createRequire(import.meta.url);
const { chromium } = require('/home/boxd/workspace/bawa-hero-switcher-v2-fix/apps/web/node_modules/playwright-core');

const BASE = 'http://localhost:5173/bawa';
const EXE = '/home/boxd/.cache/ms-playwright/chromium-1255/chrome-linux64/chrome';
const OUT = '/home/boxd/workspace/bawa-hero-switcher-v2-fix/shots';
fs.mkdirSync(OUT, { recursive: true });

const EF = '0xde0B295669a9FD93d5F28D9Ec85E40f4cb697BAe';
const SECOND = '1A1zP1eP5QGefi2DMPTfTL5SLmv7DivfNa';
const SECOND_EVM = '0x742d35Cc6634C0532925a3b844Bc454e4438f44e';
const MODE = process.argv[2] || 'd';
const WIDTHS = [390, 412, 1280];
const HEIGHTS = { 390: 844, 412: 890, 1280: 900 };

async function heroMeasure(page) {
  return await page.evaluate(() => {
    const q = (s) => document.querySelector(s);
    const headerP = [...document.querySelectorAll('p')].find((p) => p.textContent.trim() === 'Portfolio balance');
    if (!headerP) return { error: 'no Portfolio balance header found', bodyStart: (document.body.innerText || '').slice(0, 300) };
    const card = headerP.closest('div[class*="rounded"]') || headerP.parentElement.parentElement;
    const r = (el) => { if (!el) return null; const b = el.getBoundingClientRect(); return { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width), h: Math.round(b.height), top: Math.round(b.top), bottom: Math.round(b.bottom) }; };
    const btn = q('#hero-wallet');
    const figureP = [...card.querySelectorAll('p')].find((p) => /text-display-lg/.test(p.className));
    const skeleton = q('[aria-label="Loading balances"]');
    const badge = [...card.querySelectorAll('[data-slot="badge"]')].map((b) => b.textContent.trim());
    const cardStyle = getComputedStyle(card);
    const innerW = card.clientWidth - parseFloat(cardStyle.paddingLeft) - parseFloat(cardStyle.paddingRight);
    const cardText = card.innerText || '';
    return {
      card: r(card),
      cardInnerWidth: Math.round(innerW),
      docScrollW: document.documentElement.scrollWidth, winInnerW: window.innerWidth,
      header: r(headerP),
      headerFontSize: getComputedStyle(headerP).fontSize,
      switcherButton: btn ? { rect: r(btn), text: btn.textContent.trim(), expanded: btn.getAttribute('aria-expanded') } : null,
      oldSelectPresent: !!q('select#hero-wallet'),
      gapCaptionToButton: btn ? Math.round(btn.getBoundingClientRect().top - headerP.parentElement.getBoundingClientRect().bottom) : null,
      gapButtonToFigure: btn && figureP ? Math.round(figureP.getBoundingClientRect().top - btn.getBoundingClientRect().bottom) : null,
      figure: figureP ? { rect: r(figureP), text: figureP.textContent.trim(), fontSize: getComputedStyle(figureP).fontSize } : null,
      skeletonPresent: !!skeleton,
      badges: badge,
      shortAddrOccurrences: (cardText.match(/0x[0-9a-fA-F]{4}…[0-9a-fA-F]{4}/g) || []).length,
      btcAddrOccurrences: (cardText.match(/1A1zP1…vfNa/g) || []).length,
      heroParagraphs: [...card.querySelectorAll('p')].map((p) => p.textContent.trim()),
      cardText: cardText.slice(0, 1000),
    };
  });
}

async function shotHero(page, name) {
  const clip = await page.evaluate(() => {
    const p = [...document.querySelectorAll('p')].find((x) => x.textContent.trim() === 'Portfolio balance');
    if (!p) return null;
    const card = p.closest('div[class*="rounded"]') || p.parentElement.parentElement;
    const b = card.getBoundingClientRect();
    return { x: b.x, y: Math.max(0, b.y - 8), width: b.width, height: b.height + 16 };
  });
  await page.screenshot({ path: OUT + '/' + name + '.png' });
  if (clip) await page.screenshot({ path: OUT + '/' + name + '-hero.png', clip });
}

async function logMeasure(page, tag) {
  const m = await heroMeasure(page);
  console.log('MEASURE-' + tag + ' ' + JSON.stringify(m));
  return m;
}

async function waitSettled(page, secs = 150) {
  let last = '';
  let stable = 0;
  for (let i = 0; i < secs / 2; i++) {
    const t = await page.evaluate(() => {
      const p = [...document.querySelectorAll('p')].find((x) => x.textContent.trim() === 'Portfolio balance');
      if (!p) return 'NO-HERO';
      const card = p.closest('div[class*="rounded"]') || p.parentElement.parentElement;
      return (card.innerText || '').replace(/\s+/g, ' ').slice(0, 400);
    });
    const done = /Balances updated/.test(t) && !/Refreshing/.test(t);
    if (t === 'NO-HERO') { stable++; if (stable >= 3) { console.log('SETTLED-NO-HERO'); return t; } await page.waitForTimeout(2000); continue; }
    if (done && t === last) { stable++; if (stable >= 2) { console.log('SETTLED after ~' + (i * 2) + 's: ' + t.slice(0, 220)); return t; } }
    else if (done) { stable = 0; last = t; }
    else { stable = 0; last = t; }
    await page.waitForTimeout(2000);
  }
  console.log('SETTLE-TIMEOUT last: ' + last.slice(0, 220));
  return last;
}

async function selectWallet(page, label) {
  await page.locator('#hero-wallet').click();
  await page.waitForTimeout(600);
  const item = page.locator('#hero-wallet-menu button', { hasText: label }).first();
  await item.click();
  await page.waitForTimeout(400);
}

async function addWatchOnly(page, address, label) {
  await page.goto(BASE + '/import-wallet?mode=watch-only', { waitUntil: 'domcontentloaded', timeout: 60000 });
  await page.waitForTimeout(1200);
  await page.locator('#wallet-xpub').fill(address);
  await page.waitForTimeout(1500);
  if (label) await page.locator('#wallet-label').fill(label);
  await page.getByRole('button', { name: /^Add$/ }).click();
  await page.waitForTimeout(2500);
  const txt = await page.evaluate(() => (document.body.innerText || '').slice(0, 900));
  console.log('ADD-WATCH ' + address.slice(0, 10) + ' -> ' + JSON.stringify(txt.slice(0, 500)));
}

async function createVault(page) {
  await page.goto(BASE + '/create-wallet', { waitUntil: 'domcontentloaded', timeout: 60000 });
  await page.waitForTimeout(1200);
  await page.getByRole('button', { name: /Generate recovery phrase/i }).click();
  await page.waitForTimeout(1500);
  const boxes = page.locator('[role="checkbox"]');
  for (let i = 0; i < (await boxes.count()); i++) {
    if ((await boxes.nth(i).getAttribute('aria-checked')) !== 'true') await boxes.nth(i).click();
  }
  await page.waitForTimeout(500);
  const ack = page.getByRole('button', { name: /I understand — show my recovery phrase/i });
  if (await ack.count()) { await ack.click(); await page.waitForTimeout(1500); }
  let phraseWords = [];
  try {
    const t = await page.evaluate(() => (document.body.innerText || ''));
    const m = [...t.matchAll(/(\d+)\.\s*\n([a-z]+)/g)].map((x) => ({ n: parseInt(x[1], 10), w: x[2] }));
    if (m.length === 24) phraseWords = m.sort((a, b) => a.n - b.n).map((x) => x.w);
    console.log('PHRASE-WORDS-READ=' + phraseWords.length);
  } catch (e) { console.log('PHRASE-READ-FAIL ' + String(e).slice(0, 120)); }
  for (let step = 0; step < 10; step++) {
    const state = await page.evaluate(() => ({
      url: location.pathname + location.search,
      text: (document.body.innerText || '').slice(0, 500),
      buttons: [...document.querySelectorAll('button')].map((b) => b.textContent.trim().replace(/\s+/g, ' ')).filter(Boolean),
    }));
    console.log('VAULT-STEP ' + step + ' url=' + state.url + ' buttons=' + JSON.stringify(state.buttons));
    if (/dashboard|portfolio balance/i.test(state.text) && !/step \d of 4/i.test(state.text)) { console.log('VAULT-DONE at step ' + step); return true; }
    if (/Step 4 of 4|Wallet ready/.test(state.text)) {
      console.log('VAULT-DONE step4, going home');
      await page.goto(BASE + '/', { waitUntil: 'domcontentloaded', timeout: 60000 });
      await page.waitForTimeout(1500);
      return true;
    }
    if (/Step 3 of 4/.test(state.text) && phraseWords.length === 24) {
      const nums = [...state.text.matchAll(/Word (\d+)/g)].map((x) => parseInt(x[1], 10));
      const inputs = page.locator('input');
      for (let i = 0; i < Math.min(nums.length, await inputs.count()); i++) {
        await inputs.nth(i).fill(phraseWords[nums[i] - 1]);
      }
      console.log('VAULT-CONFIRM-FILLED words ' + JSON.stringify(nums));
      await page.waitForTimeout(400);
    }
    const btn = page.getByRole('button', { name: /continue|next|done|finish|go to wallet|open wallet|view wallet|i've written|i wrote|i have written|written them down|confirm|i understand|create wallet|complete/i }).first();
    if (await btn.count()) { await btn.click(); await page.waitForTimeout(1500); continue; }
    const cb = page.locator('[role="checkbox"]').first();
    if (await cb.count()) { await cb.click(); await page.waitForTimeout(800); continue; }
    console.log('VAULT-STUCK — no continue button found');
    return false;
  }
  return false;
}

async function captureStates(ctx, tag, selections) {
  for (const w of WIDTHS) {
    const page = await ctx.newPage();
    page.on('pageerror', (e) => console.log('PAGEERROR', String(e).slice(0, 200)));
    await page.setViewportSize({ width: w, height: HEIGHTS[w] });
    await page.goto(BASE + '/', { waitUntil: 'domcontentloaded', timeout: 60000 });
    await waitSettled(page, 150);
    await page.waitForTimeout(1000);
    await logMeasure(page, tag + '-' + w + '-default');
    await shotHero(page, tag + '-' + w + '-default');
    // Menu open shot (mobile bottom sheet / desktop dropdown).
    await page.locator('#hero-wallet').click();
    await page.waitForTimeout(800);
    await page.screenshot({ path: OUT + '/' + tag + '-' + w + '-menu.png' });
    const menuText = await page.evaluate(() => document.querySelector('#hero-wallet-menu')?.innerText || 'NO-MENU');
    console.log('MENU-' + tag + '-' + w + ' ' + JSON.stringify(menuText.slice(0, 500)));
    await page.keyboard.press('Escape');
    await page.waitForTimeout(400);
    for (const sel of selections) {
      const btnText = await page.locator('#hero-wallet').innerText().catch(() => '');
      if (btnText.trim().startsWith(sel)) continue;
      await selectWallet(page, sel);
      await waitSettled(page, 150);
      await page.waitForTimeout(800);
      const slug = sel.toLowerCase().replace(/[^a-z0-9]+/g, '-').slice(0, 24);
      await logMeasure(page, tag + '-' + w + '-' + slug);
      await shotHero(page, tag + '-' + w + '-' + slug);
    }
    await page.close();
  }
}

const browser = await chromium.launch({ executablePath: EXE, args: ['--no-sandbox'] });
try {
  if (MODE === 'd' || MODE === 'g') {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const p = await ctx.newPage();
    const ok = await createVault(p);
    console.log('VAULT-CREATED=' + ok);
    if (ok) await addWatchOnly(p, EF, '');
    await p.close();
    if (MODE === 'g') {
      for (const w of WIDTHS) {
        const pg = await ctx.newPage();
        await pg.setViewportSize({ width: w, height: HEIGHTS[w] });
        await pg.goto(BASE + '/', { waitUntil: 'commit', timeout: 60000 });
        await pg.waitForTimeout(500);
        await shotHero(pg, 'g-load-' + w + '-t05');
        await logMeasure(pg, 'g-load-' + w + '-t05');
        await pg.waitForTimeout(1000);
        await shotHero(pg, 'g-load-' + w + '-t15');
        await logMeasure(pg, 'g-load-' + w + '-t15');
        await waitSettled(pg, 150);
        await shotHero(pg, 'g-load-' + w + '-settled');
        await logMeasure(pg, 'g-load-' + w + '-settled');
        await pg.close();
      }
    } else {
      await captureStates(ctx, 'd-vault-watch', ['My wallet', '0xde0B']);
    }
    await ctx.close();
  } else if (MODE === 'c') {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const p = await ctx.newPage();
    await addWatchOnly(p, EF, 'EF');
    await addWatchOnly(p, SECOND, 'Second');
    await p.close();
    await captureStates(ctx, 'c-watch', ['EF', 'Second']);
    await ctx.close();
  } else if (MODE === 'f') {
    // Partial forcing: block both ETH RPCs so the EF hero collapses to a
    // partial total; the figure must stay one line with a Partial badge.
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    await ctx.route('**/*', (route) => {
      const url = route.request().url();
      if (url.includes('ethereum-rpc.publicnode.com') || url.includes('eth.drpc.org')) return route.abort();
      return route.continue();
    });
    const p = await ctx.newPage();
    await addWatchOnly(p, EF, 'EF');
    await p.close();
    for (const w of WIDTHS) {
      const pg = await ctx.newPage();
      await pg.setViewportSize({ width: w, height: HEIGHTS[w] });
      await pg.goto(BASE + '/', { waitUntil: 'domcontentloaded', timeout: 60000 });
      await waitSettled(pg, 150);
      await pageWait(pg, 1000);
      await logMeasure(pg, 'f-partial-' + w);
      await shotHero(pg, 'f-partial-' + w);
      await pg.close();
    }
    await ctx.close();
  } else if (MODE === 'd6') {
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const p = await ctx.newPage();
    await addWatchOnly(p, EF, 'EF');
    // Second EVM address: expect "already watched" notice, NO success toast.
    await p.goto(BASE + '/import-wallet?mode=watch-only', { waitUntil: 'domcontentloaded', timeout: 60000 });
    await p.waitForTimeout(1200);
    await p.locator('#wallet-xpub').fill(SECOND_EVM);
    await p.waitForTimeout(1500);
    await p.getByRole('button', { name: /^Add$/ }).click();
    await p.waitForTimeout(1200);
    await p.screenshot({ path: OUT + '/d6-second-evm-390.png' });
    const bodyText = await p.evaluate(() => document.body.innerText || '');
    console.log('D6-BODY ' + JSON.stringify(bodyText.slice(0, 800)));
    console.log('D6-HAS-ADDED-TOAST ' + /Watch-only wallet added/.test(bodyText));
    console.log('D6-HAS-NOTHING-CHANGED ' + /Nothing changed/.test(bodyText));
    await p.close();
    await ctx.close();
  } else if (MODE === 'a') {
    // Fresh profile, no wallet: the Welcome screen, no hero at all.
    const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const p = await ctx.newPage();
    await p.goto(BASE + '/', { waitUntil: 'domcontentloaded', timeout: 60000 });
    await p.waitForTimeout(2500);
    await p.screenshot({ path: OUT + '/a-fresh-390.png' });
    const fBody = await p.evaluate(() => document.body.innerText || '');
    console.log('FRESH-HOME ' + JSON.stringify(fBody.slice(0, 400)));
    console.log('FRESH-HAS-HERO ' + /Portfolio balance/.test(fBody));
    await p.close();
    await ctx.close();
  }
} finally {
  await browser.close();
}

async function pageWait(pg, ms) { await pg.waitForTimeout(ms); }
