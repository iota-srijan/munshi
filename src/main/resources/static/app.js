// Small helpers shared by both pages. Text from customers is only ever set as text, never as HTML.
export function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children.filter(c => c !== null && c !== undefined && c !== false));
  return node;
}

export async function api(path, method = 'GET', body) {
  const token = document.cookie.match(/XSRF-TOKEN=([^;]+)/)?.[1];
  const response = await fetch(path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token && { 'X-XSRF-TOKEN': decodeURIComponent(token) }) },
    body: body === undefined ? undefined : JSON.stringify(body)
  });
  if (response.status === 401) { location.href = '/login'; throw new Error('Please log in'); }
  const text = await response.text();
  const data = text ? JSON.parse(text) : null;
  if (!response.ok) throw new Error(data?.detail ?? 'That did not work (' + response.status + ')');
  return data;
}
