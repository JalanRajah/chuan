import { readFileSync, writeFileSync } from 'node:fs'
const read = (name) => readFileSync('dist/' + name, 'utf8')
const safe = (str) => str.replace(/<\/script/gi, '<\\/script')
const license = readFileSync('LICENSES.txt', 'utf8') + '\n' + read('dependencies.md')
const html = read('index.html')
  .replace(
    '<head>',
    `<head>
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data: blob:; media-src data:; form-action 'none'; base-uri 'none'">`,
  )
  .replace(
    /<script type="module" crossorigin src="\.\/([^"]+)"><\/script>/,
    (_, js) => '<script type="module">' + safe(read(js)) + '</script>',
  )
  .replace(
    /<link rel="stylesheet" crossorigin href="\.\/([^"]+)">/,
    (_, css) => '<style>' + read(css) + '</style>',
  )
  .replace('</body>', () => '<script id="licenses" type="text/plain">' + safe(license) + '</script></body>')
if (
  html.includes('./assets/') ||
  !html.includes('data:video/mp4;base64,') ||
  !html.includes('data:image/png;base64,')
) {
  throw new Error('Preview still has external dependencies')
}
// Vite may inline a static photo twice when a minified conditional reads it.
const chunks = new Map()
let count = 0
const page = html.replace(/<script type="module">([\s\S]*?)<\/script>/, (_, source) => {
  const items = Array.from(source.matchAll(/`(data:(?:image|video)\/[^;`]+;base64,[a-zA-Z0-9+/=]{20000,})`/g))
  for (const [, s] of items) {
    if (!chunks.has(s)) chunks.set(s, '_chuanAsset' + count++)
  }
  for (const [data, name] of chunks) source = source.split('`' + data + '`').join(name)
  const constants = Array.from(chunks)
    .map(([data, name]) => 'const ' + name + '=`' + data + '`;')
    .join('\n')
  return '<script type="module">' + constants + '\n' + source + '</script>'
})
writeFileSync('dist/Chuan-Brand.html', page)
