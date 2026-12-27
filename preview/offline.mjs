import { readFileSync, writeFileSync } from 'node:fs'
const read = name => readFileSync('dist/' + name, 'utf8')
const safe = str => str.replace(/<\/script/gi, '<\\/script')
const license = readFileSync('LICENSES.txt', 'utf8') + '\n' + read('dependencies.md')
const html = read('index.html')
  .replace('<head>',`<head>
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data: blob:; media-src data:; form-action 'none'; base-uri 'none'">`)
  .replace(/<script type="module" crossorigin src="\.\/([^"]+)"><\/script>/, (_, js) => '<script type="module">'+safe(read(js))+'</script>')
  .replace(/<link rel="stylesheet" crossorigin href="\.\/([^"]+)">/, (_, css) => '<style>'+read(css)+'</style>')
  .replace('</body>', () => '<script id="licenses" type="text/plain">'+safe(license)+'</script></body>')
if (html.includes('./assets/') || !html.includes('data:video/mp4;base64,') || !html.includes('data:image/png;base64,')) {
  throw new Error('Preview still has external dependencies')
}
writeFileSync('dist/Chuan-Brand.html',html)
