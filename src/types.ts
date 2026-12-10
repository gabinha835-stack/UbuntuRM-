export interface AppConfig {
  currencySymbol: string;
  currencyPosition: 'prefix' | 'suffix';
  themeColor: 'blue' | 'slate' | 'indigo' | 'emerald' | 'amber' | 'rose' | 'violet' | 'sky';
  dateFormat: string;
}

export interface Store {
  id: string;
  name: string;
  segment: string;
  location: string;
  creditLimit: number;
  contactPerson: string;
  phone: string;
  notes?: string;
  createdAt: string;
}

export type AmortizationSystem = 'price' | 'sac';

export interface FinancingPlan {
  id: string;
  storeId: string;
  title: string;
  principal: number; // Funding amount
  interestRate: number; // Interest rate in percentage
  interestPeriod: 'monthly' | 'yearly';
  installmentsCount: number; // Term length in installments
  amortizationSystem: AmortizationSystem;
  startDate: string; // ISO String (Date YYYY-MM-DD)
  additionalCosts: number; // Fees or setup costs
  notes?: string;
  status: 'active' | 'completed' | 'draft';
  createdAt: string;
}

export interface InstallmentPayment {
  installmentNumber: number;
  dueDate: string;
  installmentValue: number;
  interestPortion: number;
  amortizationPortion: number;
  outstandingBalance: number; // Saldo devedor restante pós-parcela
  isPaid: boolean;
  paymentDate?: string;
}

// Payment record tracking for actual payments made inside local state
export interface PaymentHistoryItem {
  id: string;
  planId: string;
  installmentNumber: number;
  amountPaid: number;
  paymentDate: string;
}
