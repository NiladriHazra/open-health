// Vercel AI Gateway (OpenAI-compatible): chat and strict JSON.

const CHAT_MODEL = 'deepseek/deepseek-v4.1-flash-1214';

function gateway(apiKey) {
  // Worker credentials are scoped to the canonical gateway. Only legacy jobs read local config.
  const base = apiKey === undefined && process.env.AI_GATEWAY_BASE_URL
    ? process.env.AI_GATEWAY_BASE_URL.replace(/\/$/, '')
    : 'https://ai-gateway.vercel.sh/v1';
  const key = apiKey === undefined ? process.env.AI_GATEWAY_API_KEY : apiKey;
  if (!key) throw new Error('AI_GATEWAY_API_KEY is not set on the function');
  return async (path, body) => {
    const res = await fetch(base + path, {
      method: 'POST',
      headers: { Authorization: `Bearer ${key}`, 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    const text = await res.text();
    if (!res.ok) throw new Error(`gateway ${path} ${res.status}: ${text.slice(0, 300)}`);
    return JSON.parse(text);
  };
}

/** Chat, structured memory updates and summaries all use one server-selected model. */
export async function complete(messages, { schema, schemaName, effort = 'high', apiKey } = {}) {
  const post = gateway(apiKey);
  const body = { model: CHAT_MODEL, messages, stream: false, reasoning: { effort } };
  if (schema) body.response_format = { type: 'json_schema', json_schema: { name: schemaName, strict: true, schema } };
  const data = await post('/chat/completions', body);
  const text = data.choices?.[0]?.message?.content?.trim();
  if (!text) throw new Error(`empty reply from ${CHAT_MODEL}`);
  return { text, model: CHAT_MODEL };
}

/** Same rule as the app: no em or en dashes in anything Atom says. */
export const cleanAi = (s) => s.replace(/\s*[—–]\s*/g, ', ').replace(/,\s*,/g, ',');
