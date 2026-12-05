import { useExtraPage } from '@/api/hooks/extra/useExtraPage'
import { CmschPage } from '@/common-components/layout/CmschPage'
import Markdown from '@/common-components/Markdown'
import { PageStatus } from '@/common-components/PageStatus'
import { useParams } from 'react-router'

const ExtraPage = () => {
  const params = useParams()
  const { data, isLoading, isError } = useExtraPage(params.slug || '')

  if (isError || isLoading || !data) return <PageStatus isLoading={isLoading} isError={isError} />

  return (
    <CmschPage title={data.title}>
      <h1 className="text-3xl font-bold font-heading">{data.title}</h1>
      <div className="mt-5">
        <Markdown text={data.content} />
      </div>
    </CmschPage>
  )
}

export default ExtraPage
