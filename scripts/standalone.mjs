import { readFileSync, writeFileSync } from 'node:fs'

// Produce a single offline development preview that can be opened without a dev server.
const read = (path) => readFileSync('dist/' + path, 'utf8')
const escapeScript = (text) => text.replace(/<\/script/gi, '<\\/script')
const html = read('index.html')
  .replace(
    /<script type="module" crossorigin src="\.\/([^"]+)"><\/script>/,
    (_, path) => '<script type="module">' + escapeScript(read(path)) + '</script>',
  )
  .replace(
    /<link rel="stylesheet" crossorigin href="\.\/([^"]+)">/,
    (_, path) => '<style>' + read(path) + '</style>',
  )
  .replace(
    '</body>',
    () =>
      '<script type="text/plain" id="licenses">' +
      escapeScript(
        read('liquid-glass-license.txt') +
          '\n' +
          read('dependencies.md') +
          '\n' +
          readFileSync('fixtures/credits.txt', 'utf8'),
      ) +
      '</script></body>',
  )
if (html.includes('crossorigin src="./') || html.includes('href="./assets/'))
  throw new Error('未能嵌入构建产物')
writeFileSync('dist/Chuan.html', html)
