const app = require('./app');
const log = require('./utils/logger');
const { PORT } = require('./config/facebook.config');

// Entry point chỉ chịu trách nhiệm mở cổng HTTP.
app.listen(PORT, () => {
    log.info('service_ready', { port: PORT });
});
