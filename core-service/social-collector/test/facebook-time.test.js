const { test } = require('node:test');
const assert = require('node:assert/strict');
const { selectRecentPostTime, readPostTime } = require('../src/utils/facebook-time.util');

const now = Date.parse('2026-12-03T12:00:00Z');
const select = (value, kind = 'label') => selectRecentPostTime([{ value, kind }], now);

test('accepts exact three-hour boundary, rejects older and future timestamps', () => {
    assert.equal(select('2026-12-03T09:00:00Z', 'datetime').postedAt, '2026-12-03T09:00:00.000Z');
    assert.equal(select('2026-12-03T08:59:59Z', 'datetime'), null);
    assert.equal(select('2026-12-03T12:00:01Z', 'datetime'), null);
    assert.equal(select(String(now / 1000), 'unix').postedAtEstimated, false);
    assert.equal(select('2026-12-03T09:00:00'), null);
});

test('handles Vietnamese and English relative labels conservatively', () => {
    for (const label of ['vừa xong', 'just now', '30 phút', '30 minutes ago', '2 giờ', '2h', '179 phút']) {
        assert.equal(select(label).postedAtEstimated, true, label);
    }
    for (const label of ['3 giờ', '3 hours ago', '180 phút', '1 ngày', 'Yesterday', '', 'cần cứu hộ 2 giờ']) {
        assert.equal(select(label), null, label);
    }
});

test('prefers exact metadata and does not let a recent label override an old timestamp', () => {
    assert.equal(selectRecentPostTime([
        { value: '2026-12-03T08:00:00Z', kind: 'datetime' },
        { value: '2 giờ', kind: 'label' },
    ], now), null);
    assert.equal(selectRecentPostTime([
        { value: '2026-12-03T09:00:00Z', kind: 'datetime' },
        { value: '3 giờ', kind: 'label' },
    ], now).postedAtEstimated, false);
});

test('reads publication metadata only, excluding content, comments and other articles', async () => {
    const { chromium } = require('playwright');
    const browser = await chromium.launch({
        headless: true,
        ...(process.env.TEST_BROWSER_CHANNEL ? { channel: process.env.TEST_BROWSER_CHANNEL } : {}),
    });
    try {
        const page = await browser.newPage();
        await page.setContent(`
            <article role="article">
              <a href="/groups/1/posts/10"><time datetime="2026-12-03T10:00:00Z">2 giờ</time></a>
              <div id="recent">Help <time datetime="2020-01-01T00:00:00Z"></time></div>
              <div role="article"><a href="/groups/1/posts/11">1 ngày</a></div>
            </article>
            <article role="article">
              <a href="/groups/1/posts/20">1 ngày</a>
              <div id="old">Help</div>
              <a href="/groups/1/posts/20?comment_id=1">1 phút</a>
            </article>
            <article role="article"><div id="unknown">Đã đăng 1 phút trước</div></article>
            <div>
              <header><span>Quản trị viên</span><a role="link" href="#"><span>5 phút</span></a></header>
              <div><div><div><div><div id="deep" data-ad-preview="message">Help</div></div></div></div></div>
            </div>
            <div>
              <header><span role="link"><span>6</span> <span>phút</span></span><span style="display:none">1 ngày</span></header>
              <div id="span-time" data-ad-preview="message">Help</div>
            </div>
            <div>
              <div><span>2 phút</span><div data-ad-preview="message">Another post</div></div>
              <div><div id="no-header" data-ad-preview="message">Help without timestamp</div></div>
            </div>
        `);
        assert.equal((await readPostTime(page.locator('#recent'), now)).postedAt, '2026-12-03T10:00:00.000Z');
        assert.equal(await readPostTime(page.locator('#old'), now), null);
        assert.equal(await readPostTime(page.locator('#unknown'), now), null);
        assert.equal((await readPostTime(page.locator('#deep'), now)).postedAt, '2026-12-03T11:55:00.000Z');
        assert.equal((await readPostTime(page.locator('#span-time'), now)).postedAt, '2026-12-03T11:54:00.000Z');
        assert.equal(await readPostTime(page.locator('#no-header'), now), null);
    } finally {
        await browser.close();
    }
});
