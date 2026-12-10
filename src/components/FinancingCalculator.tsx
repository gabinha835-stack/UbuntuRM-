import React, { useState, useEffect } from 'react';
import { Calculator, Plus, Eye, Check, AlertCircle, Info, Landmark, CalendarRange, Coins } from 'lucide-react';
import { AppConfig, Store, FinancingPlan, InstallmentPayment, AmortizationSystem } from '../types';
import { generateAmortizationSchedule, formatCurrency } from '../utils/finance';
import { ThemeStyle } from '../utils/theme';

interface FinancingCalculatorProps {
  config: AppConfig;
  stores: Store[];
  onAddPlan: (plan: FinancingPlan) => void;
  theme: ThemeStyle;
}

export default function FinancingCalculator({
  config,
  stores,
  onAddPlan,
  theme,
}: FinancingCalculatorProps) {
  // Input states
  const [storeId, setStoreId] = useState('');
  const [title, setTitle] = useState('');
  const [principal, setPrincipal] = useState<number>(80000);
  const [interestRate, setInterestRate] = useState<number>(2.2);
  const [interestPeriod, setInterestPeriod] = useState<'monthly' | 'yearly'>('monthly');
  const [installmentsCount, setInstallmentsCount] = useState<number>(12);
  const [amortizationSystem, setAmortizationSystem] = useState<AmortizationSystem>('sac');
  const [startDate, setStartDate] = useState(new Date().toISOString().split('T')[0]);
  const [additionalCosts, setAdditionalCosts] = useState<number>(1000);
  const [notes, setNotes] = useState('');

  // Live simulation table
  const [previewSchedule, setPreviewSchedule] = useState<InstallmentPayment[]>([]);
  const [errorMsg, setErrorMsg] = useState('');
  const [successMsg, setSuccessMsg] = useState(false);

  // Re-run simulation on input change instantly
  useEffect(() => {
    if (principal > 0 && installmentsCount > 0 && interestRate >= 0) {
      const schedule = generateAmortizationSchedule({
        principal,
        interestRate,
        interestPeriod,
        installmentsCount,
        amortizationSystem,
        startDate,
        additionalCosts,
      });
      setPreviewSchedule(schedule);
    } else {
      setPreviewSchedule([]);
    }
  }, [principal, interestRate, interestPeriod, installmentsCount, amortizationSystem, startDate, additionalCosts]);

  // Set default store on load if stores exist
  useEffect(() => {
    if (stores.length > 0 && !storeId) {
      setStoreId(stores[0].id);
    }
  }, [stores, storeId]);

  const handleSave = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg('');
    setSuccessMsg(false);

    if (!storeId) {
      setErrorMsg('Por favor, selecione uma loja conveniada.');
      return;
    }
    if (!title.trim()) {
      setErrorMsg('O título do financiamento é obrigatório.');
      return;
    }
    if (principal <= 0) {
      setErrorMsg('O valor financiado deve ser maior do que zero.');
      return;
    }
    if (interestRate < 0) {
      setErrorMsg('A taxa de juros não pode ser negativa.');
      return;
    }
    if (installmentsCount < 1 || installmentsCount > 120) {
      setErrorMsg('O prazo de parcelamento deve ser entre 1 e 120 meses.');
      return;
    }

    // Check if store credit limit will be exceeded
    const selectedStore = stores.find(s => s.id === storeId);
    if (selectedStore) {
      // In a real app we'd also pull active totals, let's keep it simple or do warning
      if (principal > selectedStore.creditLimit) {
        if (!confirm(`Atenção: O valor financiado (${formatCurrency(principal, config.currencySymbol, config.currencyPosition)}) excede o limite de crédito total cadastrado na loja (${formatCurrency(selectedStore.creditLimit, config.currencySymbol, config.currencyPosition)}). Deseja continuar mesmo assim?`)) {
          return;
        }
      }
    }

    const newPlan: FinancingPlan = {
      id: `plan-${Date.now()}`,
      storeId,
      title: title.trim(),
      principal,
      interestRate,
      interestPeriod,
      installmentsCount,
      amortizationSystem,
      startDate,
      additionalCosts,
      notes: notes.trim(),
      status: 'active',
      createdAt: new Date().toISOString().split('T')[0]
    };

    onAddPlan(newPlan);
    setSuccessMsg(true);
    
    // Clear form fields
    setTitle('');
    setNotes('');
    
    // Fade success message out
    setTimeout(() => {
      setSuccessMsg(false);
    }, 4000);
  };

  // Preview insights calculations
  const totalPrincipalPlusFees = principal + additionalCosts;
  const totalInterestCalculated = previewSchedule.reduce((acc, curr) => acc + curr.interestPortion, 0);
  const finalCostCalculated = totalPrincipalPlusFees + totalInterestCalculated;
  const firstPayment = previewSchedule[0]?.installmentValue || 0;
  const lastPayment = previewSchedule[previewSchedule.length - 1]?.installmentValue || 0;

  return (
    <section className="bg-white rounded-xl border border-gray-100 p-6 shadow-xs" id="calculator-section">
      <div className="flex items-center justify-between mb-6 pb-3 border-b border-gray-50">
        <div>
          <h3 className="text-xl font-bold text-gray-900 tracking-tight flex items-center gap-2">
            <Calculator className={`w-5 h-5 ${theme.text}`} />
            Novo Financiamento & Simulador Instantâneo
          </h3>
          <p className="text-xs text-gray-500 mt-1">
            Preencha as condições comerciais e consulte a tabela de parcelamento instantaneamente antes de oficializar o contrato.
          </p>
        </div>
      </div>

      {stores.length === 0 ? (
        <div className="bg-amber-50 border border-amber-200 text-amber-800 text-xs rounded-xl p-5 flex flex-col items-center justify-center gap-3">
          <Landmark className="w-8 h-8 text-amber-500" />
          <p className="font-semibold text-center leading-relaxed">
            Nenhuma loja conveniada cadastrada! <br />
            Para criar um plano de financiamento, você precisa primeiro cadastrar uma Loja para vincular a linha de crédito.
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-8">
          {/* Main Form Fields (Left Side 5 columns) */}
          <form onSubmit={handleSave} className="lg:col-span-5 space-y-4" id="contract-form">
            {errorMsg && (
              <div className="bg-rose-50 border border-rose-200 text-rose-800 text-xs px-3 py-2.5 rounded-lg flex items-center gap-2">
                <AlertCircle className="w-4.5 h-4.5 text-rose-500 shrink-0" />
                <span>{errorMsg}</span>
              </div>
            )}

            {successMsg && (
              <div className="bg-emerald-50 border border-emerald-200 text-emerald-800 text-xs px-3 py-2.5 rounded-lg flex items-center gap-2 font-medium">
                <Check className="w-4.5 h-4.5 text-emerald-600 shrink-0" />
                <span>Financiamento contratado e inserido com sucesso!</span>
              </div>
            )}

            {/* Associate Store */}
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-gray-700">Loja Vinculada</label>
              <select
                id="calc-store-select"
                value={storeId}
                onChange={(e) => setStoreId(e.target.value)}
                className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
              >
                {stores.map((s) => {
                  const hasSpent = 0; // standard placeholder
                  return (
                    <option key={s.id} value={s.id}>
                      {s.name} ({s.segment})
                    </option>
                  );
                })}
              </select>
            </div>

            {/* Title / Description */}
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-gray-700">Identificação do Contrato / Finalidade</label>
              <input
                type="text"
                value={title}
                id="calc-title-input"
                placeholder="Ex: Reforma Frigorífico ou Estoque Páscoa"
                onChange={(e) => setTitle(e.target.value)}
                className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
              />
            </div>

            {/* Principal Financial Value */}
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700 flex items-center gap-1.5">
                  <Coins className="w-3.5 h-3.5 text-gray-400" />
                  Valor Financiado ({config.currencySymbol})
                </label>
                <input
                  type="number"
                  value={principal || ''}
                  id="calc-principal-input"
                  placeholder="Ex: 50000"
                  onChange={(e) => setPrincipal(Math.max(0, Number(e.target.value)))}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition font-mono"
                />
              </div>

              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">TAC / Tarifas Extras ({config.currencySymbol})</label>
                <input
                  type="number"
                  value={additionalCosts || ''}
                  id="calc-fees-input"
                  placeholder="Ex: 1200"
                  onChange={(e) => setAdditionalCosts(Math.max(0, Number(e.target.value)))}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition font-mono"
                />
              </div>
            </div>

            {/* Interest setting */}
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">Taxa de Juros (%)</label>
                <input
                  type="number"
                  step="0.01"
                  value={interestRate || ''}
                  id="calc-rate-input"
                  placeholder="Ex: 2.2"
                  onChange={(e) => setInterestRate(Math.max(0, Number(e.target.value)))}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition font-mono"
                />
              </div>

              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">Periodicidade</label>
                <select
                  value={interestPeriod}
                  id="calc-period-select"
                  onChange={(e) => setInterestPeriod(e.target.value as any)}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                >
                  <option value="monthly">Ao Mês (% a.m.)</option>
                  <option value="yearly">Ao Ano (% a.a.)</option>
                </select>
              </div>
            </div>

            {/* Installments + System */}
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">Nº de Parcelas (Prazo)</label>
                <input
                  type="number"
                  value={installmentsCount || ''}
                  id="calc-installments-input"
                  placeholder="Ex: 12"
                  onChange={(e) => setInstallmentsCount(Math.max(1, Number(e.target.value)))}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition font-mono"
                />
              </div>

              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">Sistema de Amortização</label>
                <select
                  value={amortizationSystem}
                  id="calc-system-select"
                  onChange={(e) => setAmortizationSystem(e.target.value as any)}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                >
                  <option value="sac">SAC (Amortização Constante)</option>
                  <option value="price">PRICE (Parcelas Constantes)</option>
                </select>
              </div>
            </div>

            {/* Date Picker */}
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-gray-700 flex items-center gap-1.5">
                <CalendarRange className="w-3.5 h-3.5 text-gray-400" />
                Data de Assinatura do Contrato
              </label>
              <input
                type="date"
                value={startDate}
                id="calc-date-input"
                onChange={(e) => setStartDate(e.target.value)}
                className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition font-mono"
              />
            </div>

            {/* Additional details */}
            <div className="space-y-1">
              <label className="block text-xs font-semibold text-gray-700">Observações contratuais</label>
              <textarea
                value={notes}
                id="calc-notes-input"
                rows={2}
                placeholder="Acordos extras de carência, fiadores, etc..."
                onChange={(e) => setNotes(e.target.value)}
                className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
              />
            </div>

            <button
              type="submit"
              id="calc-save-btn"
              className={`w-full py-2.5 cursor-pointer text-xs font-bold text-white rounded-lg transition shadow-md flex items-center justify-center gap-2 ${theme.primary} ${theme.hover}`}
            >
              <Plus className="w-4.5 h-4.5" />
              Oficializar e Registrar Financiamento
            </button>
          </form>

          {/* Instant pre-visualization sheet (Right Side 7 columns) */}
          <div className="lg:col-span-7 flex flex-col justify-between space-y-4 bg-gray-50/50 p-6 rounded-xl border border-gray-100" id="live-amortization-sheet">
            <div>
              <div className="flex items-center justify-between mb-4">
                <h4 className="text-xs font-bold text-gray-500 uppercase tracking-wider flex items-center gap-2">
                  <Eye className="w-4 h-4 text-gray-400" />
                  Visualização Prévia do Fluxo
                </h4>
                <div className="text-right">
                  <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md text-[10px] font-bold bg-gray-100 text-gray-600 font-mono uppercase">
                    Modo: {amortizationSystem.toUpperCase()}
                  </span>
                </div>
              </div>

              {/* Snapshot aggregates */}
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 bg-white p-4 rounded-xl border border-gray-100 shadow-xxs mb-5 text-xs">
                <div>
                  <span className="text-[10px] text-gray-400 block font-mono">JUROS ESTIMADOS</span>
                  <span className="font-bold text-gray-800 font-mono">
                    {formatCurrency(totalInterestCalculated, config.currencySymbol, config.currencyPosition)}
                  </span>
                </div>
                <div>
                  <span className="text-[10px] text-gray-400 block font-mono">CUSTO TOTAL</span>
                  <span className="font-bold text-gray-800 font-mono">
                    {formatCurrency(finalCostCalculated, config.currencySymbol, config.currencyPosition)}
                  </span>
                </div>
                <div>
                  <span className="text-[10px] text-gray-400 block font-mono">PRIMEIRA PARCELA</span>
                  <span className="text-emerald-700 font-bold font-mono">
                    {formatCurrency(firstPayment, config.currencySymbol, config.currencyPosition)}
                  </span>
                </div>
                <div>
                  <span className="text-[10px] text-gray-400 block font-mono">ÚLTIMA PARCELA</span>
                  <span className="text-indigo-700 font-bold font-mono">
                    {formatCurrency(lastPayment, config.currencySymbol, config.currencyPosition)}
                  </span>
                </div>
              </div>

              {/* Fast interactive schedule previews */}
              <div className="overflow-x-auto max-h-[340px] rounded-lg border border-gray-150 shadow-inner bg-white">
                <table className="w-full text-left border-collapse text-xs">
                  <thead className="bg-gray-100 text-gray-500 sticky top-0 uppercase font-mono text-[10px] border-b border-gray-150 z-10">
                    <tr>
                      <th className="py-2.5 px-3 font-semibold text-center w-12">Nº</th>
                      <th className="py-2.5 px-3 font-semibold">Vencimento</th>
                      <th className="py-2.5 px-3 font-semibold text-right">Amortização</th>
                      <th className="py-2.5 px-3 font-semibold text-right">Juros (i)</th>
                      <th className="py-2.5 px-3 font-semibold text-right bg-emerald-50/50 text-emerald-800">Valor Parcela</th>
                      <th className="py-2.5 px-3 font-semibold text-right">Saldo Devedor</th>
                    </tr>
                  </thead>
                  <tbody>
                    {previewSchedule.map((row) => (
                      <tr key={row.installmentNumber} className="border-b border-gray-100 hover:bg-slate-50/75 transition-colors font-mono">
                        <td className="py-2 px-3 text-center text-gray-400 font-semibold">{row.installmentNumber}</td>
                        <td className="py-2 px-3 text-gray-600 font-medium">
                          {row.dueDate.split('-').reverse().join('/')}
                        </td>
                        <td className="py-2 px-3 text-right text-gray-650">
                          {formatCurrency(row.amortizationPortion, config.currencySymbol, config.currencyPosition)}
                        </td>
                        <td className="py-2 px-3 text-right text-gray-650">
                          {formatCurrency(row.interestPortion, config.currencySymbol, config.currencyPosition)}
                        </td>
                        <td className="py-2 px-3 text-right font-bold text-gray-800 bg-emerald-50/10">
                          {formatCurrency(row.installmentValue, config.currencySymbol, config.currencyPosition)}
                        </td>
                        <td className="py-2 px-3 text-right text-gray-500 text-[11px]">
                          {formatCurrency(row.outstandingBalance, config.currencySymbol, config.currencyPosition)}
                        </td>
                      </tr>
                    ))}

                    {previewSchedule.length === 0 && (
                      <tr>
                        <td colSpan={6} className="text-center py-10 text-gray-400">
                          Configure um valor, prazo e taxa para gerar a tabela de simulação prévia.
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>
            </div>

            {/* Note alert context */}
            <div className="flex gap-2.5 p-3.5 bg-sky-50 rounded-lg border border-sky-100 text-xxs text-sky-850 leading-relaxed max-w-full">
              <Info className="w-4 h-4 text-sky-600 shrink-0 mt-0.5" />
              <div>
                <p className="font-semibold">Nota Comercial do Sistema:</p>
                <p className="text-sky-700 mt-0.5">
                  Este simulador utiliza as convenções bancárias nacionais. Tarifas administrativas (TAC) são somadas diretamente ao custo inicial do capital mutuado. Alterar o símbolo monetário no painel de configurações aplicará a nova formatação instantaneamente a todas as colunas acima.
                </p>
              </div>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
