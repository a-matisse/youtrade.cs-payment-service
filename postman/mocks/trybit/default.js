// Local fixtures derived from docs.trybit.com/api-reference-v2/{create-invoice,invoice-information}.
// These control routes are test-only; no provider credentials or real transfers are used.
const http = require('http');
const json = { 'Content-Type': 'application/json' };
const financeInvoices = Array.from({ length: 101 }, (_, index) => ({
  uuid: 'INV-FINANCE-' + (index + 1), order_id: 'finance-trybit-order-' + (index + 1),
  created: '2024-02-29 10:00:00.000000', status: index === 0 || index === 100 ? 'overpaid' : 'created',
  date_finished: '2024-02-29 10:10:00.000000', amount_usd: 10,
  currency: { code: 'LTC', network: { code: 'litecoin' } },
  amount_paid: '0.12', amount_paid_usd: '12', received: '0.11', received_usd: '11',
  side_commission: 'client', side_commission_cc: 'merchant', service_fee: '0.01', service_fee_usd: '1',
  tx_list: ['finance-transaction-trybit']
}));

http.createServer(async (req, res) => {
  const reply = (code, body) => { res.writeHead(code, json); res.end(JSON.stringify(body)); };
  try {
    const body = req.body || {};
    const shop = {
      'Token test-api-key': 'test-shop',
      'Token second-api-key': 'second-shop'
    }[req.headers.authorization];
    const invoiceKey = 'trybit.invoice.' + shop;
    if (req.method === 'POST' && req.url === '/v2/invoice/create') {
      if (!shop) return reply(401, { status: 'error' });
      if (body.shop_id !== shop || body.currency !== 'USD' || typeof body.amount !== 'number'
          || body.amount <= 0 || !body.order_id) return reply(400, { status: 'error' });
      const lifetime = body.add_fields && body.add_fields.time_to_pay;
      if (!lifetime || lifetime.hours !== 1 || lifetime.minutes !== 0) {
        return reply(400, { status: 'error', message: 'Expected a one-hour invoice lifetime' });
      }
      const invoice = {
        uuid: 'INV-89UX09KA', status: 'created', order_id: body.order_id,
        amount: 0.034187, amount_usd: body.amount, amount_in_fiat: body.amount,
        link: 'https://pay.trybit.com/89UX09KA', fiat_currency: 'USD'
      };
      await pm.state.set(invoiceKey, invoice);
      return reply(200, { status: 'success', result: invoice });
    }
    if (req.method === 'POST' && req.url === '/v2/invoice/merchant/list') {
      if (!shop) return reply(401, { status: 'error' });
      if (!/^\d{2}\.\d{2}\.\d{4}$/.test(body.start) || !/^\d{2}\.\d{2}\.\d{4}$/.test(body.end)
          || !Number.isInteger(body.offset) || body.offset < 0 || !Number.isInteger(body.limit)
          || body.limit < 1 || body.limit > 100) return reply(400, { status: 'error' });
      const invoice = await pm.state.get(invoiceKey);
      const items = body.start === '29.02.2024' && body.end === '29.02.2024'
        ? (shop === 'test-shop' ? financeInvoices : [])
        : (invoice ? [invoice] : []);
      return reply(200, { status: 'success', result: items.slice(body.offset, body.offset + body.limit), all_count: items.length });
    }
    if (req.method === 'POST' && req.url === '/v2/invoice/merchant/info') {
      if (!shop) return reply(401, { status: 'error' });
      const failure = await pm.state.get('trybit.failure');
      if (failure === 'upstream') return reply(503, { status: 'error' });
      if (failure === 'invalid-json') { res.writeHead(200, json); return res.end('not-json'); }
      if (failure === 'api-error') return reply(200, { status: 'error', result: {} });
      if (!Array.isArray(body.uuids)) return reply(400, { status: 'error' });
      const invoice = await pm.state.get(invoiceKey);
      const items = shop === 'test-shop' ? financeInvoices.filter(x => body.uuids.includes(x.uuid)) : [];
      if (invoice && body.uuids.includes(invoice.uuid)) items.push(invoice);
      return reply(200, { status: 'success', result: items });
    }
    // Test control route: emulate confirmation without sending cryptocurrency.
    if (req.method === 'POST' && req.url === '/__control') {
      const invoice = await pm.state.get('trybit.invoice.test-shop');
      if (invoice && body.status) {
        invoice.status = body.status;
        invoice.date_finished = body.date_finished ?? null;
        invoice.amount_paid_usd = body.amount_paid_usd ?? null;
        await pm.state.set('trybit.invoice.test-shop', invoice);
      }
      await pm.state.set('trybit.failure', body.failure || null);
      return reply(200, { ok: true });
    }
    return reply(501, { error: 'Not modeled by this contract fixture' });
  } catch (_) {
    return reply(500, { error: 'Fixture failed' });
  }
}).listen(process.env.PORT || 4500);
