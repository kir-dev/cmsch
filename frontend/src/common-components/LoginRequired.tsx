import { Navigate } from 'react-router'

export function LoginRequired() {
  sessionStorage.setItem('path', location.pathname + location.search)
  return <Navigate to="/login" />
}
