import { canVisit } from './accountAccess.js'

export async function refreshProfileAfterForbidden(auth, token, router, fetchProfile) {
  const sessionVersion = auth.sessionVersion
  if (token !== auth.token) return false

  const user = await fetchProfile(token)
  if (token !== auth.token || sessionVersion !== auth.sessionVersion) return false

  auth.user = user
  const route = router.currentRoute.value
  if ((user.passwordChangeRequired && route.path !== '/haslo')
      || (user.privacyAcknowledgementRequired && route.path !== '/ochrona-danych')
      || (!user.privacyAcknowledgementRequired && route.path === '/ochrona-danych')
      || !canVisit(user, route)) {
    await router.replace(auth.home)
  }
  return true
}
