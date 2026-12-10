import { Store, FinancingPlan, AppConfig } from '../types';

export const defaultAppConfig: AppConfig = {
  currencySymbol: 'R$',
  currencyPosition: 'prefix',
  themeColor: 'blue',
  dateFormat: 'DD/MM/YYYY'
};

export const initialStores: Store[] = [
  {
    id: 'store-1',
    name: 'Supermercado Aliança',
    segment: 'Alimentos e Bebidas',
    location: 'Av. Paulista, 1200 - São Paulo',
    creditLimit: 350000,
    contactPerson: 'Roberto Carlos',
    phone: '(11) 98765-4321',
    notes: 'Cliente preferencial desde 2022. Baixo índice de atraso.',
    createdAt: '2025-01-15'
  },
  {
    id: 'store-2',
    name: 'Eletro Lar & Móveis',
    segment: 'Varejo e Eletrodomésticos',
    location: 'Rua das Flores, 450 - Curitiba',
    creditLimit: 600000,
    contactPerson: 'Juliana Mendes',
    phone: '(41) 99888-7766',
    notes: 'Loja líder regional em vendas de cozinhas planejadas.',
    createdAt: '2025-02-10'
  },
  {
    id: 'store-3',
    name: 'Moda Fashion S.A.',
    segment: 'Vestuário e Calçados',
    location: 'Plaza Shopping, Piso L2 - Campinas',
    creditLimit: 150000,
    contactPerson: 'Marcio Silva',
    phone: '(19) 97123-0987',
    notes: 'Financiamento focado em reforma de vitrine e estoque de inverno.',
    createdAt: '2025-03-01'
  }
];

export const initialPlans: FinancingPlan[] = [
  {
    id: 'plan-1',
    storeId: 'store-1',
    title: 'Sistemas de Refrigeração ECO',
    principal: 120000,
    interestRate: 1.8, // 1.8% a.m.
    interestPeriod: 'monthly',
    installmentsCount: 12,
    amortizationSystem: 'sac',
    startDate: '2026-01-10',
    additionalCosts: 1500,
    notes: 'Instalação de freezers ecológicos com redução de pegada de carbono.',
    status: 'active',
    createdAt: '2026-01-10'
  },
  {
    id: 'plan-2',
    storeId: 'store-2',
    title: 'Capital de Giro de Natal',
    principal: 300000,
    interestRate: 24, // 24% a.a. (approx 2% a.m.)
    interestPeriod: 'yearly',
    installmentsCount: 18,
    amortizationSystem: 'price',
    startDate: '2025-11-05',
    additionalCosts: 5000,
    notes: 'Aporte de estoque para vendas de final de ano.',
    status: 'active',
    createdAt: '2025-11-05'
  },
  {
    id: 'plan-3',
    storeId: 'store-3',
    title: 'Expansão Vitrine e Fachada',
    principal: 45000,
    interestRate: 1.5,
    interestPeriod: 'monthly',
    installmentsCount: 6,
    amortizationSystem: 'price',
    startDate: '2026-03-01',
    additionalCosts: 800,
    notes: 'Projeto visual assinado por arquiteto moderno.',
    status: 'completed',
    createdAt: '2026-03-01'
  }
];

// Pre-configured list of paid installments (which we will load if not present so user sees historical ticks)
export const initialInstallmentPaidStates: Record<string, boolean[]> = {
  // plan-1 has 12 installments, let's mark first 4 as paid
  'plan-1': [true, true, true, true, false, false, false, false, false, false, false, false],
  // plan-2 has 18 installments, let's mark first 6 as paid
  'plan-2': [true, true, true, true, true, true, false, false, false, false, false, false, false, false, false, false, false, false],
  // plan-3 has 6 installments, all are paid (completed)
  'plan-3': [true, true, true, true, true, true]
};
