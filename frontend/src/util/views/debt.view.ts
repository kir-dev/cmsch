export interface DebtView {
  id: number
  product: string
  price: number
  sellerName: string
  representativeName: string
  payed: boolean
  shipped: boolean
  icons: string
}

export interface DebtDto {
  debts: DebtView[]
}
