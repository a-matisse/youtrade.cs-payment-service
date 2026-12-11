const http = require('http');
const crypto = require('crypto');

const accounts = {
  'test-merchant': { key: 'test-heleket-key', project: 'lis-tm' },
  'second-merchant': { key: 'second-heleket-key', project: 'twister-pay' }
};
const sharedKey = 'shared-heleket-key';
const invoices = new Map();
const ownershipAttempts = new Map();
const rejectedCreations = new Set();
const financeInvoices = {
  'test-merchant': [{
    uuid: 'e73ad92d-cfaf-457b-a055-cbfeab57f815', order_id: 'finance-heleket-order',
    amount: '10.00', status: 'paid_over', is_final: true, created_at: '2024-02-29T10:00:00Z',
    payment_amount: '11.00', payment_amount_usd: '11.00', merchant_amount: '10.75',
    currency: 'USD', payer_currency: 'USDT', network: 'tron',
    convert: { to_currency: 'USDC', amount: '10.50', rate: '0.976744186' }
  }],
  'second-merchant': [{
    uuid: 'e73ad92d-cfaf-457b-a055-cbfeab57f816', order_id: 'other-finance-order',
    amount: '3.00', status: 'paid', is_final: true, created_at: '2024-02-29T11:00:00Z',
    payment_amount: '3.00', payment_amount_usd: '3.00', merchant_amount: '2.85', payer_currency: 'USDT'
  }]
};

http.createServer((req, res) => {
  const reply = (code, body) => {
    res.writeHead(code, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(body));
  };
  const path = new URL(req.url, 'http://localhost');
  if (req.method !== 'POST' || !['/v1/payment', '/v1/payment/info', '/v1/payment/list'].includes(path.pathname)) {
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

  if (path.pathname === '/v1/payment/list') {
    if (!/^\d{4}-\d{2}-\d{2} 00:00:00$/.test(body.date_from)
        || !/^\d{4}-\d{2}-\d{2} 00:00:00$/.test(body.date_to)) return reply(422, { state: 1 });
    const start = body.date_from.slice(0, 10);
    const end = body.date_to.slice(0, 10);
    const matching = financeInvoices[merchant].filter(x => x.created_at.slice(0, 10) >= start
      && x.created_at.slice(0, 10) < end);
    return reply(200, { state: 0, result: { items: matching, paginate: { nextCursor: null } } });
  }

  if (path.pathname === '/v1/payment/info') {
    if (Object.keys(body).length !== 1 || !body.uuid) return reply(422, { state: 1 });
    const financeInvoice = financeInvoices[merchant].find(x => x.uuid === body.uuid);
    if (financeInvoice) return reply(200, { state: 0, result: financeInvoice });
    const invoice = invoices.get(body.uuid);
    if (invoice?.merchant !== merchant) return reply(404, { state: 1 });
    const retry = /^retry-ownership-(1|2)$/.exec(invoice.payment.order_id);
    if (retry) {
      const attempt = (ownershipAttempts.get(body.uuid) || 0) + 1;
      ownershipAttempts.set(body.uuid, attempt);
      if (attempt <= Number(retry[1])) return reply(503, { state: 1 });
    }
    return reply(200, { state: 0, result: invoice.payment });
  }

  if (body.url_callback !== 'https://pay.example.com/webhook/heleket/' + account.project
      || body.currency !== 'USD' || typeof body.amount !== 'string' || !body.order_id) {
    return reply(400, { state: 1 });
  }
  if (body.order_id.startsWith('retry-creation-') && !rejectedCreations.has(body.order_id)) {
    rejectedCreations.add(body.order_id);
    return reply(503, { state: 1 });
  }
  const payment = {
    uuid: crypto.randomUUID(),
    order_id: body.order_id, amount: body.amount, url: 'https://pay.heleket.hk/pay/' + merchant
  };
  invoices.set(payment.uuid, { merchant, payment });
  return reply(200, { state: 0, result: payment });
}).listen(process.env.PORT || 4500);
