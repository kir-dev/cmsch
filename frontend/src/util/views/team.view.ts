import type { TaskCategoryPreview } from './task.view'

export type TeamDashboardView = {
  memberCount: number
  points: number
  leaderboardPlace: number
  teamName: string
  bannerUrl: string
  creatorName: string
  teamId: string
  riddles: {
    maxCount: number
    solvedCount: number
  }
  task: {
    categories: TaskCategoryPreview[]
  }
}

export type OptionalTeamView = {
  status: TeamStatus
  team?: TeamView
}

export const TeamStatus = {
  PLAYING: 'PLAYING',
  NOT_VISIBLE: 'NOT_VISIBLE'
}
export type TeamStatus = (typeof TeamStatus)[keyof typeof TeamStatus]

export type TeamView = {
  coverUrl: string
  description: string
  descriptionRejected: boolean
  descriptionRejectionReason?: string
  leaderNotes: string
  points: number
  members: TeamMemberView[]
  applicants: TeamMemberView[]
  joinEnabled: boolean
  leaveEnabled: boolean
  joinCancellable: boolean
  ownTeam: boolean
  stats: TeamStatView[]
  taskCategories?: TeamTaskCategoriesView[]
  forms?: TeamFormView[]
  logo?: string
} & TeamListItemView

export type TeamStatView = { name: string; value1: string; value2?: string; navigate?: string; percentage?: number }

export type TeamLabelView = {
  name: string
  color?: string
  description?: string
}

export type TeamListItemView = {
  id: number
  name: string
  labels?: TeamLabelView[]
  introduction?: string
  logo?: string
}

export type TeamMemberView = {
  name: string
  id: number
  isAdmin: boolean
  isYou: boolean
}

export type TeamTaskCategoriesView = {
  name: string
  completed: number
  outOf: number
  id: number | null | undefined
  navigate: number | null | undefined
}

export type TeamFormView = {
  name: string
  filled: boolean
  availableUntil: number
  url: string
}

export const TeamResponses = {
  ALREADY_IN_GROUP: 'ALREADY_IN_GROUP',
  JOINING_DISABLED: 'JOINING_DISABLED',
  NOT_JOINABLE: 'NOT_JOINABLE',
  ALREADY_SUBMITTED_JOIN_REQUEST: 'ALREADY_SUBMITTED_JOIN_REQUEST',
  OK: 'OK',
  INVALID_NAME: 'INVALID_NAME',
  USED_NAME: 'USED_NAME',
  CREATION_DISABLED: 'CREATION_DISABLED',
  INSUFFICIENT_PERMISSIONS: 'INSUFFICIENT_PERMISSIONS',
  OK_RELOG_REQUIRED: 'OK_RELOG_REQUIRED',
  LEAVING_DISABLED: 'LEAVING_DISABLED',
  LEADERS_CANNOT_LEAVE: 'LEADERS_CANNOT_LEAVE',
  NOT_LEAVEABLE: 'NOT_LEAVEABLE',
  GROUP_NOT_FOUND: 'GROUP_NOT_FOUND',
  INTERNAL_ERROR: 'INTERNAL_ERROR',
  ERROR: 'ERROR'
}
export type TeamResponses = (typeof TeamResponses)[keyof typeof TeamResponses]

export const TeamResponseMessages: Record<TeamResponses, string> = {
  [TeamResponses.OK]: 'Sikeres művelet!',
  [TeamResponses.ALREADY_IN_GROUP]: 'Már egy csapat tagja vagy.',
  [TeamResponses.ALREADY_SUBMITTED_JOIN_REQUEST]: 'Már jelentkeztél egy csapatba.',
  [TeamResponses.NOT_JOINABLE]: 'Nem lehet csatlakozni.',
  [TeamResponses.JOINING_DISABLED]: 'Csatlakozás letiltva.',
  [TeamResponses.INVALID_NAME]: 'Érvénytelen név.',
  [TeamResponses.USED_NAME]: 'Név már használatban.',
  [TeamResponses.CREATION_DISABLED]: 'Létrehozás letiltva.',
  [TeamResponses.INSUFFICIENT_PERMISSIONS]: 'Nincs jogosultságod.',
  [TeamResponses.OK_RELOG_REQUIRED]: 'Sikeres, újbóli bejelentkezés szükséges.',
  [TeamResponses.LEAVING_DISABLED]: 'Távozás letiltva.',
  [TeamResponses.LEADERS_CANNOT_LEAVE]: 'Csapatkapitányként nem hagyhatod el a csapatot.',
  [TeamResponses.NOT_LEAVEABLE]: 'Ezt a csoportot nem hagyhatod el.',
  [TeamResponses.GROUP_NOT_FOUND]: 'A csapat nem található.',
  [TeamResponses.INTERNAL_ERROR]: 'Belső hiba történt.',
  [TeamResponses.ERROR]: 'Sikertelen művelet!'
}

export interface CreateTeamDto {
  name: string
}

export interface TeamEditDto {
  description: string
  logo?: File
}
