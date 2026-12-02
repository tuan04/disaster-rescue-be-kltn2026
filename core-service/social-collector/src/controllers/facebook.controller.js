const facebookService = require('../services/facebook.service');
const log = require('../utils/logger');

// Controller chỉ xử lý HTTP; việc mở trình duyệt và crawl thuộc service.
async function getPosts(req, res) {
    try {
        const posts = await facebookService.collectPosts();
        res.json({ total: posts.length, posts });
    } catch (error) {
        log.error('collection_request_failed', { errorType: error.name || 'Error' });
        res.status(500).json({
            error: 'FACEBOOK_COLLECT_FAILED',
            message: error.message,
        });
    }
}

module.exports = { getPosts };
