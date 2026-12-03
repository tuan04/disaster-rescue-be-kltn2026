const log = require('../utils/logger');
const { chromium } = require('playwright');
const {
    AUTH_STATE_PATH,
    MAX_POSTS_PER_GROUP,
    MAX_SCROLLS,
    CONCURRENCY,
    POST_MESSAGE_SELECTOR,
    loadGroups,
} = require('../config/facebook.config');
const { generatePostId, extractPostId } = require('../utils/facebook-post.util');
const { inspectPostTime } = require('../utils/facebook-time.util');

// Service giữ toàn bộ nghiệp vụ crawl, không phụ thuộc req/res của Express.
async function collectGroup(context, groupId) {

    const page = await context.newPage();

    const groupUrl =
        `https://www.facebook.com/groups/${groupId}`;

    const collectedPosts = new Map();
    let readablePosts = 0;
    const timeResults = new Map();

    log.info('group_collection_started', { groupId });

    try {

        await page.goto(
            groupUrl,
            {
                waitUntil: 'domcontentloaded',
                timeout: 60000
            }
        );

        // Chờ nội dung thực sự hiển thị thay vì đoán thời gian tải trang.
        // Nếu bị chuyển về đăng nhập hoặc DOM thay đổi, trả lỗi để phía gọi biết.
        await page.locator(POST_MESSAGE_SELECTOR)
            .first()
            .waitFor({ state: 'visible', timeout: 20000 })
            .catch(() => {
                throw new Error(
                    `[${groupId}] Không tìm thấy nội dung bài viết sau 20 giây. ` +
                    'Kiểm tra phiên đăng nhập, quyền truy cập group hoặc selector Facebook.'
                );
            });


        // ==================================================
        // COLLECT CÁC POST ĐANG HIỆN TRONG DOM
        // ==================================================

        async function collectVisiblePosts() {

            const postMessages = page.locator(
                POST_MESSAGE_SELECTOR
            );

            const count =
                await postMessages.count();

            log.debug('group_posts_visible', { groupId, count });


            for (let i = 0; i < count; i++) {

                if (
                    collectedPosts.size >=
                    MAX_POSTS_PER_GROUP
                ) {
                    return;
                }

                try {

                    const messageElement =
                        postMessages.nth(i);


                    // ==================================================
                    // CLICK "XEM THÊM"
                    // ==================================================

                    const seeMore =
                        messageElement.getByText(
                            'Xem thêm',
                            {
                                exact: true
                            }
                        );

                    if (
                        await seeMore.count() > 0
                    ) {

                        await seeMore
                            .first()
                            .click()
                            .catch(() => {});

                        await page.waitForTimeout(200);
                    }


                    // ==================================================
                    // CONTENT
                    // ==================================================

                    const text =
                        await messageElement
                            .innerText()
                            .catch(() => '');

                    const cleanText = text
                        .replace(/…\s*Xem thêm/g, '')
                        .replace(/Xem thêm/g, '')
                        .replace(/Ẩn bớt/g, '')
                        .trim();


                    if (!cleanText) {
                        continue;
                    }


                    readablePosts++;
                    const { publicationTime, reason } = await inspectPostTime(messageElement, Date.now());
                    timeResults.set(generatePostId(groupId, cleanText), reason || 'RECENT');
                    if (reason === 'OUTSIDE_TIME_WINDOW') {
                        log.debug('post_time_filter_skipped', { groupId, reason });
                        continue;
                    }

                    // ==================================================
                    // TÌM CONTAINER CHỨA LINKS
                    // ==================================================

                    const postContainer =
                        messageElement.locator(
                            'xpath=../../..'
                        );


                    const links =
                        await postContainer
                            .locator('a')
                            .evaluateAll(
                                anchors =>
                                    anchors
                                        .map(a => a.href)
                                        .filter(Boolean)
                            )
                            .catch(() => []);


                    // ==================================================
                    // THỬ LẤY POST ID THẬT
                    // ==================================================

                    const extracted =
                        extractPostId(links);

                    let postId;
                    let isGeneratedPostId;


                    if (extracted) {

                        postId =
                            extracted.postId;

                        isGeneratedPostId =
                            false;

                    } else {

                        postId =
                            generatePostId(
                                groupId,
                                cleanText
                            );

                        isGeneratedPostId =
                            true;

                        log.debug('post_id_generated', { groupId, postId });
                    }


                    // ==================================================
                    // CHỐNG TRÙNG TRONG LẦN CRAWL
                    // ==================================================

                    if (
                        collectedPosts.has(postId)
                    ) {
                        continue;
                    }


                    // ==================================================
                    // POST URL
                    // ==================================================

                    const postUrl =
                        isGeneratedPostId
                            ? groupUrl
                            : `https://www.facebook.com/groups/${groupId}/posts/${postId}`;


                    // ==================================================
                    // EXTERNAL ID
                    // ==================================================

                    const externalId =
                        `FACEBOOK_GROUP:${groupId}:${postId}`;


                    // ==================================================
                    // SAVE POST
                    // ==================================================

                    const post = {

                        externalId,

                        source:
                            'FACEBOOK',

                        groupId,

                        groupUrl,

                        postId,

                        postUrl,

                        isGeneratedPostId,

                        ...(publicationTime || { postedAt: null, postedAtEstimated: null }),

                        content:
                            cleanText,

                        collectedAt:
                            new Date()
                                .toISOString()
                    };


                    collectedPosts.set(
                        postId,
                        post
                    );


                    log.debug('post_collected', { groupId, count: collectedPosts.size });

                } catch (error) {

                    log.warn('post_collection_failed', { groupId, index: i + 1, errorType: error.name || 'Error' });
                }
            }
        }


        // ==================================================
        // SCROLL + COLLECT
        // ==================================================

        for (
            let scroll = 0;
            scroll < MAX_SCROLLS;
            scroll++
        ) {

            log.debug('group_scroll_started', { groupId, scroll: scroll + 1 });


            await collectVisiblePosts();


            if (
                collectedPosts.size >=
                MAX_POSTS_PER_GROUP
            ) {

                log.debug('group_collection_limit_reached', { groupId, limit: MAX_POSTS_PER_GROUP });

                break;
            }


            await page.evaluate(() => {

                window.scrollBy({
                    top:
                        window.innerHeight * 2,

                    behavior:
                        'smooth'
                });

            });


            await page.waitForTimeout(2000);
        }


        // Collect thêm lần cuối
        if (
            collectedPosts.size <
            MAX_POSTS_PER_GROUP
        ) {

            await collectVisiblePosts();
        }

        // Không báo thành công với mảng rỗng khi các bài đều không đọc được.
        if (readablePosts === 0) {
            throw new Error(
                `[${groupId}] Không đọc được nội dung bài viết nào; kiểm tra log lỗi từng bài.`
            );
        }

    } catch (error) {

        log.error('group_collection_failed', { groupId, errorType: error.name || 'Error' });

        // Chuyển lỗi lên API để trả HTTP 500, tránh bị hiểu là group không có bài.
        throw error;

    } finally {

        await page.close();
    }


    const posts =
        Array.from(
            collectedPosts.values()
        ).slice(
            0,
            MAX_POSTS_PER_GROUP
        );


    const timeCounts = { recent: 0, timeUnreadable: 0, outsideTimeWindow: 0 };
    for (const result of timeResults.values()) {
        if (result === 'RECENT') timeCounts.recent++;
        else if (result === 'TIME_UNREADABLE') timeCounts.timeUnreadable++;
        else timeCounts.outsideTimeWindow++;
    }
    log.info('group_collection_completed', { groupId, count: posts.length, ...timeCounts });


    return posts;
}

// Mỗi request có browser riêng; luôn giải phóng tài nguyên khi thành công hoặc lỗi.
async function collectPosts() {
    let browser;
    try {
        const groupIds = loadGroups();
        log.info('collection_started', { groupCount: groupIds.length });

        browser = await chromium.launch({
            headless: process.env.COLLECTOR_HEADLESS === 'true',
        });
        const context = await browser.newContext({ storageState: AUTH_STATE_PATH });
        const allPosts = [];

        for (let i = 0; i < groupIds.length; i += CONCURRENCY) {
            const batch = groupIds.slice(i, i + CONCURRENCY);
            log.debug('collection_batch_started', { count: batch.length });
            const results = await Promise.all(
                batch.map(groupId => collectGroup(context, groupId))
            );
            for (const posts of results) {
                allPosts.push(...posts);
            }
        }

        log.info('collection_completed', { count: allPosts.length });
        return allPosts;
    } finally {
        if (browser) {
            await browser.close().catch(error => {
                log.warn('browser_cleanup_failed', { errorType: error.name || 'Error' });
            });
        }
    }
}

module.exports = { collectPosts };
