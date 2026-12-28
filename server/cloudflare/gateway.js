// Stateless Atom requests. Only the authenticated Worker supplies the provider key.
const model = 'deepseek/deepseek-v4.1-flash-1214';
const endpoint = 'https://ai-gateway.vercel.sh/v1/chat/completions';
const image = /^data:image\/jpeg;base64,[a-zA-Z0-9+/]+=*$/;
const error = status => Response.json({ type: 'atom_unavailable' }, { status, headers: { 'cache-control': 'no-store' } });

export async function relay(input, key) {
  if (!Array.isArray(input.messages) || !input.messages.length || input.messages.length > 256) return error(400);
  const messages = [];
  let images = 0;
  for (const m of input.messages) {
    if (!['system', 'user', 'assistant', 'tool'].includes(m?.role)) return error(400);
    let content = m.content;
    if (Array.isArray(content) && m.role === 'user') {
      if (content.length > 12) return error(400);
      const parts = [];
      for (const part of content) {
        if (part?.type === 'text' && typeof part.text === 'string') parts.push({ type:'text', text:part.text });
        else if (part?.type === 'image_url' && ++images <= 10 && typeof part.image_url?.url === 'string' && image.test(part.image_url.url)) {
          parts.push({ type:'image_url', image_url:{url:part.image_url.url} });
        } else return error(400);
      }
      content = parts;
    } else if (typeof content !== 'string') return error(400);
    const message = { role:m.role, content };
    if (m.role === 'assistant' && Array.isArray(m.tool_calls)) message.tool_calls = m.tool_calls;
    if (m.role === 'tool') message.tool_call_id = m.tool_call_id;
    messages.push(message);
  }
  const body = { model, messages, stream:input.stream === true, max_tokens:8192 };
  if (['medium','high'].includes(input.reasoning?.effort)) body.reasoning = { effort:input.reasoning.effort };
  if (input.response_format?.type === 'json_schema') {
    body.response_format = { type:'json_schema', json_schema:input.response_format.json_schema };
  }
  if (input.tools !== undefined) {
    if (!Array.isArray(input.tools) || input.tools.length > 128 || input.tools.some(t => t?.type !== 'function')) return error(400);
    body.tools = input.tools.map(t => ({type:'function', function:t.function}));
    body.tool_choice = 'auto';
  }
  const result = await fetch(endpoint, {
    method:'POST', redirect:'manual',
    headers:{ authorization:'Bearer ' + key, 'content-type':'application/json' },
    body:JSON.stringify(body),
  });
  if (!result.ok) {
    await result.body?.cancel();
    return error(result.status === 429 ? 429 : 502);
  }
  return new Response(result.body, { headers:{
    'content-type':body.stream ? 'text/event-stream' : 'application/json',
    'cache-control':'private, no-store',
    'x-content-type-options':'nosniff',
  } });
}
