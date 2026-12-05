import { ApiPaths } from '@/util/paths.ts'
import { SendAnswerResponseStatus } from '@/util/views/tinder.ts'
import axios from 'axios'
import { useState } from 'react'

export const useTinderAnswerSend = () => {
  const [data, setData] = useState<SendAnswerResponseStatus>()
  const onError = (err: unknown) => {
    console.error(err)
    setData(SendAnswerResponseStatus.ERROR)
  }
  const submit = (answers: object, edit?: boolean) => {
    if (edit) {
      axios
        .put<SendAnswerResponseStatus>(ApiPaths.TINDER_ANSWERS, answers)
        .then((res) => setData(res.data))
        .catch(onError)
    } else {
      axios
        .post<SendAnswerResponseStatus>(ApiPaths.TINDER_ANSWERS, answers)
        .then((res) => setData(res.data))
        .catch(onError)
    }
  }
  return { response: data, submit }
}
