const MAX_POST_AGE_MS = 3 * 60 * 60 * 1000;

// Relative labels are rounded down by the UI. Keep the oldest possible
// timestamp too, so "3 hours" cannot admit a post almost four hours old.
function parsePostTime(value, now, kind = 'label') {
    if (typeof value !== 'string') return null;
    const text = value.replace(/[\u200e\u200f\u200b]/g, '').replace(/\s+/g, ' ').trim().toLowerCase();
    if (kind === 'unix' && /^\d{10}(?:\.\d+)?$/.test(text)) {
        const timestamp = Number(text) * 1000;
        return { timestamp, oldest: timestamp, estimated: false };
    }
    // Require an explicit timezone; never guess the server's local timezone.
    if (/^\d{4}-\d{2}-\d{2}t\d{2}:\d{2}.*(?:z|[+-]\d{2}:?\d{2})$/.test(text)) {
        const timestamp = Date.parse(text);
        return Number.isFinite(timestamp)
            ? { timestamp, oldest: timestamp, estimated: false } : null;
    }
    if (kind !== 'label') return null;
    if (/^(vừa xong|vừa đăng|just now)$/.test(text)) {
        return { timestamp: now, oldest: now - 60000, estimated: true };
    }
    const match = text.match(/^(\d+)\s*(giây|phút|giờ|ngày|tuần|s|m|h|d|w|seconds?|minutes?|hours?|days?|weeks?)(?:\s+(?:trước|ago))?$/);
    if (!match) return null;
    const unit = match[2];
    const duration = /^(giây|s|seconds?)$/.test(unit) ? 1000
        : /^(phút|m|minutes?)$/.test(unit) ? 60000
        : /^(giờ|h|hours?)$/.test(unit) ? 3600000
        : /^(ngày|d|days?)$/.test(unit) ? 86400000 : 604800000;
    const age = Number(match[1]) * duration;
    return { timestamp: now - age, oldest: now - age - duration, estimated: true };
}

function selectRecentPostTime(candidates, now) {
    const parsed = candidates.map(({ value, kind }) => parsePostTime(value, now, kind))
        .filter(Boolean);
    // Exact publication metadata takes precedence over rounded labels.
    const exact = parsed.filter(time => !time.estimated);
    const times = exact.length ? exact : parsed;
    if (!times.length) return null;
    // Conflicting/old metadata is rejected rather than guessing the newer date.
    if (times.some(time => time.timestamp > now || time.oldest < now - MAX_POST_AGE_MS)) return null;
    const time = times.reduce((oldest, current) => current.oldest < oldest.oldest ? current : oldest);
    return { postedAt: new Date(time.timestamp).toISOString(), postedAtEstimated: time.estimated };
}

async function inspectPostTime(messageElement, now) {
    const candidates = await messageElement.evaluate(message => {
        const values = [];
        const boundary = message.closest('[role="article"]');
        const messageSelector = '[data-ad-rendering-role="story_message"], [data-ad-preview="message"]';
        // Facebook may wrap the message much deeper than three parents, and
        // render the timestamp as spans or a role=link without a permalink href.
        for (let container = message.parentElement, scope = 0;
            container && scope < 12 && !container.matches('body, [role="feed"]');
            container = container.parentElement, scope++) {
            // Never expand into a wrapper containing a different post's body.
            if ([...container.querySelectorAll(messageSelector)].some(other =>
                other !== message && !other.contains(message) && !message.contains(other))) break;
            for (const element of container.querySelectorAll('time, abbr, a, span, [role="link"]')) {
            if (!(element.compareDocumentPosition(message) & Node.DOCUMENT_POSITION_FOLLOWING)
                || element.contains(message)) continue;
            const article = element.closest('[role="article"]');
            if (article !== boundary) continue;
            if (!element.getClientRects().length || getComputedStyle(element).visibility === 'hidden'
                || element.closest('[aria-hidden="true"]')) continue;
            for (const [attribute, kind] of [['datetime', 'datetime'], ['data-utime', 'unix'], ['title', 'label'], ['aria-label', 'label']]) {
                const value = element.getAttribute(attribute);
                if (value) values.push({ value, kind, scope });
            }
            values.push({ value: element.innerText || '', kind: 'label', scope });
            }
            if (container === boundary) break;
        }
        return values;
    });
    const parsed = candidates.filter(candidate => parsePostTime(candidate.value, now, candidate.kind));
    if (!parsed.length) return { publicationTime: null, reason: 'TIME_UNREADABLE' };
    // Use the nearest header with recognizable time, never another outer card.
    const scope = Math.min(...parsed.map(candidate => candidate.scope || 0));
    const publicationTime = selectRecentPostTime(parsed.filter(candidate => (candidate.scope || 0) === scope), now);
    return { publicationTime, reason: publicationTime ? null : 'OUTSIDE_TIME_WINDOW' };
}

async function readPostTime(messageElement, now) {
    return (await inspectPostTime(messageElement, now)).publicationTime;
}

module.exports = { MAX_POST_AGE_MS, parsePostTime, selectRecentPostTime, readPostTime, inspectPostTime };
