export async function menuAction(page, name) {
  await page.getByRole('button', { name: '功能菜单', exact: true }).click()
  await page.getByRole('menuitem', { name, exact: true }).click()
}

export function platform(page, name) {
  return page.getByRole('tab', { name, exact: true }).click()
}
