import { QueryClient } from '@tanstack/react-query'
import axios from 'axios'
import { API_BASE_URL } from './environment.config'

export const initAxios = () => {
  axios.defaults.baseURL = API_BASE_URL
  axios.defaults.withCredentials = true
}

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      // 4xx answers are deterministic, retrying them only delays the error page
      retry: (failureCount, error) => failureCount < 3 && !(axios.isAxiosError(error) && error.response && error.response.status < 500)
    }
  }
})
