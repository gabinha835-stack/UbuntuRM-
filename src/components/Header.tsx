import React, { useState } from 'react';
import { Settings, Coins, Palette, Building2, TrendingUp, PiggyBank, CheckCircle2 } from 'lucide-react';
import { AppConfig, Store, FinancingPlan } from '../types';
import { colorThemes, currencySymbolsList, ThemeStyle } from '../utils/theme';
import { formatCurrency } from '../utils/finance';

interface HeaderProps {
  config: AppConfig;
  onConfigChange: (newConfig: AppConfig) => void;
  stores: Store[];
  plans: FinancingPlan[];
  paidStates: Record<string, boolean[]>;
  theme: ThemeStyle;
}

export default function Header({
  config,
  onConfigChange,
  stores,
  plans,
  paidStates,
  theme,
}: HeaderProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [customSymbol, setCustomSymbol] = useState('');
  const [showCustomInput, setShowCustomInput] = useState(false);

  // Statistics calculation
  let totalFinancings = 0;
  let totalPaid = 0;
  let totalRemaining = 0;

  plans.forEach((plan) => {
    totalFinancings += plan.principal + plan.additionalCosts;
    const isPaidArray = paidStates[plan.id] || [];
    
    // Calculate values based on actual paid installments
    const n = plan.installmentsCount;
    const principalPerPeriod = plan.principal / n;
    
    // We can calculate actual value paid using the generated schedule
    // Let's approximate the schedule calculation or run exact values to be perfectly correct:
    let planPaid = 0;
    
    // Price / SAC exact payouts
    const interestRateMonthly = plan.interestPeriod === 'monthly' ? plan.interestRate / 100 : (plan.interestRate / 12) / 100;
    let balance = plan.principal;
    
    if (plan.amortizationSystem === 'sac') {
      const constAmort = plan.principal / n;
      for (let k = 1; k <= n; k++) {
        const interest = balance * interestRateMonthly;
        const totalInst = constAmort + interest;
        const isPaid = isPaidArray[k - 1];
        if (isPaid) {
          planPaid += totalInst;
        }
        balance -= constAmort;
      }
    } else {
      let payment = 0;
      if (interestRateMonthly === 0) {
        payment = plan.principal / n;
      } else {
        payment = plan.principal * (interestRateMonthly * Math.pow(1 + interestRateMonthly, n)) / (Math.pow(1 + interestRateMonthly, n) - 1);
      }
      for (let k = 1; k <= n; k++) {
        const interest = balance * interestRateMonthly;
        let amortization = payment - interest;
        if (amortization > balance || k === n) {
          amortization = balance;
        }
        const totalInst = amortization + interest;
        const isPaid = isPaidArray[k - 1];
        if (isPaid) {
          planPaid += totalInst;
        }
        balance -= amortization;
      }
    }
    
    // Add additional costs as paid if contract is active
    totalPaid += planPaid;
  });

  totalRemaining = Math.max(0, totalFinancings - totalPaid);

  const handleSymbolSelect = (val: string) => {
    if (val === 'Custom') {
      setShowCustomInput(true);
    } else {
      setShowCustomInput(false);
      onConfigChange({
        ...config,
        currencySymbol: val,
      });
    }
  };

  const handleCustomSymbolSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (customSymbol.trim()) {
      onConfigChange({
        ...config,
        currencySymbol: customSymbol.trim(),
      });
    }
  };

  return (
    <header className="mb-8" id="app-header">
      {/* Title block */}
      <div className="flex flex-col md:flex-row md:items-center md:justify-between py-6 border-b border-gray-100 gap-4">
        <div>
          <span className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold ${theme.badge} mb-2`}>
            <Building2 className="w-3 h-3" />
            Finanças Empresariais
          </span>
          <h1 className="text-3xl font-bold text-gray-900 tracking-tight font-sans">
            Controle de Financiamento de Lojas
          </h1>
          <p className="text-sm text-gray-500 mt-1 max-w-2xl font-sans">
            Gerencie parcelamentos de capital de giro, expansões e refrigeração. Customize temas, simule amortizações e acompanhe pagamentos em tempo real.
          </p>
        </div>

        {/* Configuration trigger & Quick Controls */}
        <div className="flex items-center gap-2">
          <button
            onClick={() => setIsOpen(!isOpen)}
            id="toggle-settings-btn"
            className={`cursor-pointer inline-flex items-center gap-2 px-4 py-2.5 rounded-lg border border-gray-200 bg-white text-sm font-medium text-gray-700 shadow-sm hover:bg-gray-50 transition ${isOpen ? 'ring-2 ' + theme.border : ''}`}
          >
            <Settings className={`w-4 h-4 ${isOpen ? 'animate-spin ' + theme.text : 'text-gray-400'}`} />
            Personalizar Painel
          </button>
        </div>
      </div>

      {/* Slide-out Personalization Settings */}
      {isOpen && (
        <div
          id="settings-panel"
          className="mt-4 p-6 bg-white border border-gray-200 rounded-xl shadow-md transition-all duration-300"
        >
          <div className="flex items-center justify-between mb-4 pb-2 border-b border-gray-50">
            <h3 className="font-semibold text-gray-900 tracking-tight flex items-center gap-2">
              <Palette className={`w-4 h-4 ${theme.text}`} />
              Opções de Customização
            </h3>
            <span className="text-xs text-gray-400 font-mono">Modificações aplicadas instantaneamente</span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {/* Currency Symbol change */}
            <div className="space-y-2">
              <label className="block text-xs font-semibold text-gray-600 uppercase tracking-wider flex items-center gap-1.5">
                <Coins className="w-3.5 h-3.5 text-gray-400" />
                Símbolo Monetário
              </label>
              <select
                id="currency-select"
                onChange={(e) => handleSymbolSelect(e.target.value)}
                defaultValue={currencySymbolsList.some(s => s.value === config.currencySymbol) ? config.currencySymbol : 'Custom'}
                className="w-full text-sm bg-gray-50 border border-gray-200 hover:border-gray-300 rounded-lg py-2 px-3 focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
              >
                {currencySymbolsList.map((sym) => (
                  <option key={sym.value} value={sym.value}>
                    {sym.label}
                  </option>
                ))}
              </select>

              {(showCustomInput || !currencySymbolsList.some(s => s.value === config.currencySymbol)) && (
                <form onSubmit={handleCustomSymbolSubmit} className="mt-2 flex gap-1.5">
                  <input
                    type="text"
                    id="custom-symbol-input"
                    value={customSymbol}
                    placeholder="Ex: R$ ou U$"
                    onChange={(e) => setCustomSymbol(e.target.value)}
                    className="flex-1 text-xs bg-white border border-gray-200 rounded px-2.5 py-1.5 focus:outline-none focus:ring-1 focus:ring-emerald-500"
                  />
                  <button
                    type="submit"
                    className={`px-3 py-1 text-xs font-semibold text-white rounded cursor-pointer ${theme.primary} ${theme.hover} transition`}
                  >
                    Salvar
                  </button>
                </form>
              )}
            </div>

            {/* Currency format position */}
            <div className="space-y-2">
              <label className="block text-xs font-semibold text-gray-600 uppercase tracking-wider">
                Posição do Símbolo
              </label>
              <div className="flex rounded-lg border border-gray-200 p-1 bg-gray-50">
                <button
                  onClick={() => onConfigChange({ ...config, currencyPosition: 'prefix' })}
                  id="prefix-position-btn"
                  className={`flex-1 py-1.5 text-xs font-medium rounded-md transition cursor-pointer ${config.currencyPosition === 'prefix' ? 'bg-white text-gray-900 shadow-sm' : 'text-gray-500 hover:text-gray-900'}`}
                >
                  Prefixo (Ex: {config.currencySymbol} 1.000)
                </button>
                <button
                  onClick={() => onConfigChange({ ...config, currencyPosition: 'suffix' })}
                  id="suffix-position-btn"
                  className={`flex-1 py-1.5 text-xs font-medium rounded-md transition cursor-pointer ${config.currencyPosition === 'suffix' ? 'bg-white text-gray-900 shadow-sm' : 'text-gray-500 hover:text-gray-900'}`}
                >
                  Sufixo (Ex: 1.000 {config.currencySymbol})
                </button>
              </div>
            </div>

            {/* Accent Theme Colors */}
            <div className="space-y-2">
              <label className="block text-xs font-semibold text-gray-600 uppercase tracking-wider">
                Tom de Cor do Tema
              </label>
              <div className="grid grid-cols-7 gap-1">
                {Object.values(colorThemes).map((t) => (
                  <button
                    key={t.id}
                    title={t.name}
                    onClick={() => onConfigChange({ ...config, themeColor: t.id as any })}
                    className={`h-7 rounded-md cursor-pointer transition-transform transform hover:scale-105 relative ${t.primary} ${config.themeColor === t.id ? 'ring-2 ring-offset-2 ring-gray-900 scale-105' : 'opacity-80'}`}
                  >
                    {config.themeColor === t.id && (
                      <span className="absolute inset-0 flex items-center justify-center">
                        <span className="w-1.5 h-1.5 rounded-full bg-white"></span>
                      </span>
                    )}
                  </button>
                ))}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Top Level KPIs Widgets */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 mt-6">
        <div id="kpi-total-financing" className="bg-white border border-gray-100 rounded-xl p-5 shadow-xs flex items-center gap-4">
          <div className="p-3 bg-blue-50 text-blue-600 rounded-lg">
            <TrendingUp className="w-6 h-6" />
          </div>
          <div>
            <p className="text-xs text-gray-400 font-medium uppercase font-mono tracking-wider">Mutuado Total (Principal + Taxas)</p>
            <p className="text-xl font-bold text-gray-900 tracking-tight mt-0.5">
              {formatCurrency(totalFinancings, config.currencySymbol, config.currencyPosition)}
            </p>
          </div>
        </div>

        <div id="kpi-total-paid" className="bg-white border border-gray-100 rounded-xl p-5 shadow-xs flex items-center gap-4">
          <div className="p-3 bg-emerald-50 text-emerald-600 rounded-lg">
            <CheckCircle2 className="w-6 h-6" />
          </div>
          <div>
            <p className="text-xs text-gray-400 font-medium uppercase font-mono tracking-wider">Amortizado / Pago</p>
            <p className="text-xl font-bold text-gray-900 tracking-tight mt-0.5">
              {formatCurrency(totalPaid, config.currencySymbol, config.currencyPosition)}
            </p>
          </div>
        </div>

        <div id="kpi-total-remaining" className="bg-white border border-gray-100 rounded-xl p-5 shadow-xs flex items-center gap-4">
          <div className="p-3 bg-amber-50 text-amber-600 rounded-lg">
            <PiggyBank className="w-6 h-6" />
          </div>
          <div>
            <p className="text-xs text-gray-400 font-medium uppercase font-mono tracking-wider">Saldo Devedor Ativo</p>
            <p className="text-xl font-bold text-gray-900 tracking-tight mt-0.5">
              {formatCurrency(totalRemaining, config.currencySymbol, config.currencyPosition)}
            </p>
          </div>
        </div>

        <div id="kpi-total-stores" className="bg-white border border-gray-100 rounded-xl p-5 shadow-xs flex items-center gap-4">
          <div className="p-3 bg-sky-50 text-sky-600 rounded-lg">
            <Building2 className="w-6 h-6" />
          </div>
          <div>
            <p className="text-xs text-gray-400 font-medium uppercase font-mono tracking-wider">Lojas Cadastradas</p>
            <p className="text-xl font-bold text-gray-900 tracking-tight mt-0.5">
              {stores.length} {stores.length === 1 ? 'Loja' : 'Lojas'}
            </p>
          </div>
        </div>
      </div>
    </header>
  );
}
