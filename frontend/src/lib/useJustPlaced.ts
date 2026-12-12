import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

const KEY = 'hatlanh_just_placed'

/**
 * Called by the checkout right before it leaves for the order page. The order page may be opened by a fresh page load
 * (leaveAnalytics: no analytics on order pages), which loses the navigation state, so the flag also waits in
 * sessionStorage for that address.
 */
export function markJustPlaced(path: string) {
  try {
    sessionStorage.setItem(KEY, path)
  } catch {
    // Storage blocked: the in-app navigation state still carries it
  }
}

function stored(): string | null {
  try {
    return sessionStorage.getItem(KEY)
  } catch {
    return null
  }
}

/**
 * True on the page the checkout just navigated to ({ state: { justPlaced: true } }, or markJustPlaced for this address).
 * Shown once: the flag is removed from history and from sessionStorage, so a reload shows the page without the
 * "order placed" banner.
 */
export function useJustPlaced(): boolean {
  const location = useLocation()
  const navigate = useNavigate()
  const fromState = (location.state as { justPlaced?: boolean } | null)?.justPlaced === true
  const [justPlaced] = useState(() => fromState || stored() === location.pathname)

  useEffect(() => {
    if (!justPlaced) return
    try {
      sessionStorage.removeItem(KEY)
    } catch {
      // nothing stored
    }
  }, [justPlaced])

  useEffect(() => {
    if (fromState) navigate(location.pathname + location.search + location.hash, { replace: true, state: null })
  }, [fromState, navigate, location.pathname, location.search, location.hash])

  return justPlaced
}
