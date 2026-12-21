import http from 'node:http';

/**
 * 本地联调用的 OpenAI 兼容 Mock 服务。
 *
 * 运行：node scripts/mock-openai-server.mjs
 * Android 模拟器里 Base URL 填：http://10.0.2.2:18080/v1
 * 真机同局域网时填：http://<电脑局域网 IP>:18080/v1
 */
const port = Number(process.env.MOCK_OPENAI_PORT || 18080);

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

  if (req.method === 'GET' && url.pathname === '/v1/models') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({
      object: 'list',
      data: [{ id: 'mock', object: 'model', owned_by: 'local' }]
    }));
    return;
  }

  if (req.method === 'POST' && url.pathname === '/v1/chat/completions') {
    let body = '';
    req.setEncoding('utf8');
    req.on('data', (chunk) => {
      body += chunk;
    });
    req.on('end', () => {
      let payload = {};
      try {
        payload = JSON.parse(body);
      } catch {
        // 保持 payload 为空对象，mock 仍返回 200
      }
      const messages = Array.isArray(payload.messages) ? payload.messages : [];
      const lastUser = [...messages].reverse().find((message) => message && message.role === 'user');
      const lastUserText = String(lastUser?.content ?? '');
      const reply = lastUserText.includes('连接成功')
        ? '连接成功'
        : `（Mock 回复）收到：${lastUserText.slice(0, 120)}${lastUserText.length > 120 ? '…' : ''}\n\n这是一条本地 Mock 回复，用于验证题卡的 AI 对话链路。`;

      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({
        id: 'chatcmpl-mock',
        object: 'chat.completion',
        created: Math.floor(Date.now() / 1000),
        model: payload.model || 'mock',
        choices: [{
          index: 0,
          message: { role: 'assistant', content: reply },
          finish_reason: 'stop'
        }]
      }));
    });
    return;
  }

  res.writeHead(404, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify({
    error: { message: `Unsupported mock path: ${req.method} ${url.pathname}` }
  }));
});

server.listen(port, '0.0.0.0', () => {
  console.log(`Mock OpenAI server listening on http://127.0.0.1:${port}/v1`);
  console.log(`Android emulator Base URL: http://10.0.2.2:${port}/v1`);
});
