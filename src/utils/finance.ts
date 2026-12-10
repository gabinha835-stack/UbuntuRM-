import { FinancingPlan, InstallmentPayment, AmortizationSystem } from '../types';

/**
 * Calculates monthly interest rate based on plan specifications
 */
export function getMonthlyInterestRate(ratePercent: number, period: 'monthly' | 'yearly'): number {
  if (period === 'monthly') {
    return ratePercent / 100;
  } else {
    // Standard nominal interest conversion
    return (ratePercent / 12) / 100;
  }
}

/**
 * Generates an amortization schedule for a given financing plan
 */
export function generateAmortizationSchedule(
  plan: Pick<FinancingPlan, 'principal' | 'interestRate' | 'interestPeriod' | 'installmentsCount' | 'amortizationSystem' | 'startDate' | 'additionalCosts'>
): InstallmentPayment[] {
  const {
    principal,
    interestRate,
    interestPeriod,
    installmentsCount,
    amortizationSystem,
    startDate,
  } = plan;

  const n = installmentsCount;
  const i = getMonthlyInterestRate(interestRate, interestPeriod);
  
  const schedule: InstallmentPayment[] = [];
  let outstandingBalance = principal;
  
  const startYearMonth = new Date(startDate);
  
  if (amortizationSystem === 'sac') {
    // SAC: Constant Amortization
    const constantAmortization = principal / n;
    
    for (let k = 1; k <= n; k++) {
      const interestPortion = outstandingBalance * i;
      const amortizationPortion = Math.min(constantAmortization, outstandingBalance);
      const installmentValue = amortizationPortion + interestPortion;
      
      outstandingBalance = Math.max(0, outstandingBalance - amortizationPortion);
      
      // Calculate due date
      const dueDate = new Date(startYearMonth);
      dueDate.setMonth(startYearMonth.getMonth() + k);
      
      schedule.push({
        installmentNumber: k,
        dueDate: dueDate.toISOString().split('T')[0],
        installmentValue,
        interestPortion,
        amortizationPortion,
        outstandingBalance,
        isPaid: false
      });
    }
  } else {
    // PRICE: Constant Installment
    // Price Formula: P = Principal * [i * (1+i)^n] / [(1+i)^n - 1]
    let monthlyInstallment = 0;
    
    if (i === 0) {
      monthlyInstallment = principal / n;
    } else {
      monthlyInstallment = principal * (i * Math.pow(1 + i, n)) / (Math.pow(1 + i, n) - 1);
    }
    
    for (let k = 1; k <= n; k++) {
      const interestPortion = outstandingBalance * i;
      let amortizationPortion = monthlyInstallment - interestPortion;
      
      // Prevent running over outstanding balance on precision rounding
      if (amortizationPortion > outstandingBalance || k === n) {
        amortizationPortion = outstandingBalance;
      }
      
      const installmentValue = amortizationPortion + interestPortion;
      outstandingBalance = Math.max(0, outstandingBalance - amortizationPortion);
      
      // Calculate due date
      const dueDate = new Date(startYearMonth);
      dueDate.setMonth(startYearMonth.getMonth() + k);
      
      schedule.push({
        installmentNumber: k,
        dueDate: dueDate.toISOString().split('T')[0],
        installmentValue,
        interestPortion,
        amortizationPortion,
        outstandingBalance,
        isPaid: false
      });
    }
  }
  
  return schedule;
}

/**
 * Format currency helper using custom symbols and positions
 */
export function formatCurrency(
  value: number,
  symbol: string,
  position: 'prefix' | 'suffix' = 'prefix',
  decimals: number = 2
): string {
  const formattedNumber = value.toLocaleString(undefined, {
    minimumFractionDigits: decimals,
    maximumFractionDigits: decimals,
  });
  
  if (position === 'prefix') {
    return `${symbol} ${formattedNumber}`;
  } else {
    return `${formattedNumber} ${symbol}`;
  }
}
