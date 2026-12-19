import { canVisit } from './accountAccess.js'

export async function refreshProfileAfterForbidden(auth, token, router, fetchProfile) {
  const sessionVersion = auth.sessionVersion
  if (token !== auth.token) return false

  const user = await fetchProfile(token)
  if (token !== auth.token || sessionVersion !== auth.sessionVersion) return false

  auth.user = user
  if (user.passwordChangeRequired || !canVisit(user, router.currentRoute.value)) {
    await router.replace(auth.home)
  }
  return true
}
