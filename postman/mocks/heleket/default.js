const http = require('http');
const crypto = require('crypto');

const accounts = {
  'test-merchant': { key: 'test-heleket-key', project: 'lis-tm' },
  'second-merchant': { key: 'second-heleket-key', project: 'twister-pay' }
};
const sharedKey = 'shared-heleket-key';
const invoices = new Map();

http.createServer((req, res) => {
  const reply = (code, body) => {
    res.writeHead(code, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(body));
  };
  if (req.method !== 'POST' || !['/v1/payment', '/v1/payment/info'].includes(req.url)) {
    return reply(501, { state: 1 });
  }
  const body = req.body || {};
  const merchant = req.headers.merchant;
  const account = accounts[merchant];
  if (!account) return reply(401, { state: 1 });
  const json = JSON.stringify(body).replaceAll('/', '\\/');
  if (!req.headers['content-type']?.startsWith('application/json')
      || Number(req.headers['content-length']) !== Buffer.byteLength(json)) {
    return reply(400, { state: 1 });
  }
  const signedWith = key => req.headers.sign === crypto.createHash('md5')
    .update(Buffer.from(json).toString('base64') + key).digest('hex');
  if (!signedWith(account.key) && !signedWith(sharedKey)) return reply(401, { state: 1 });

  if (req.url === '/v1/payment/info') {
    if (Object.keys(body).length !== 1 || !body.uuid) return reply(422, { state: 1 });
    const invoice = invoices.get(body.uuid);
    if (invoice?.merchant !== merchant) return reply(404, { state: 1 });
    return reply(200, { state: 0, result: invoice.payment });
  }

  if (body.url_callback !== 'https://pay.example.com/webhook/heleket/' + account.project
      || body.currency !== 'USD' || typeof body.amount !== 'string' || !body.order_id) {
    return reply(400, { state: 1 });
  }
  const payment = {
    uuid: crypto.randomUUID(),
    order_id: body.order_id, amount: body.amount, url: 'https://pay.heleket.hk/pay/' + merchant
  };
  invoices.set(payment.uuid, { merchant, payment });
  return reply(200, { state: 0, result: payment });
}).listen(process.env.PORT || 4500);
