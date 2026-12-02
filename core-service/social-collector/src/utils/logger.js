// Only pass non-sensitive counts/IDs; never pass payloads, URLs or error messages.
const levels = { debug: 10, info: 20, warn: 30, error: 40 };
function write(level, event, fields = {}) {
    const minimum = levels[(process.env.LOG_LEVEL || 'info').toLowerCase()] || levels.info;
    if (levels[level] < minimum) return;
    const entry = { ...fields, timestamp: new Date().toISOString(), level: level.toUpperCase(), service: 'social-collector', event };
    const line = JSON.stringify(entry);
    if (level === 'error' || level === 'warn') console.error(line);
    else console.log(line);
}
module.exports = Object.fromEntries(Object.keys(levels).map(level => [level, (event, fields) => write(level, event, fields)]));
