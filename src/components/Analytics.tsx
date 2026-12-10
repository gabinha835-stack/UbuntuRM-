import React, { useState } from 'react';
import { AreaChart, TrendingDown, BookOpen, BarChart3, Receipt, Sparkles } from 'lucide-react';
import { AppConfig, FinancingPlan, Store } from '../types';
import { generateAmortizationSchedule, formatCurrency } from '../utils/finance';
import { ThemeStyle } from '../utils/theme';

interface AnalyticsProps {
  config: AppConfig;
  plans: FinancingPlan[];
  stores: Store[];
  theme: ThemeStyle;
  paidStates: Record<string, boolean[]>;
}

export default function Analytics({ config, plans, stores, theme, paidStates }: AnalyticsProps) {
  const [sandboxPrincipal, setSandboxPrincipal] = useState<number>(100000);
  const [sandboxRate, setSandboxRate] = useState<number>(2.0);
  const [sandboxInstallments, setSandboxInstallments] = useState<number>(12);

  // Sandbox data generation for the comparisons
  const sacPlanMock = {
    principal: sandboxPrincipal,
    interestRate: sandboxRate,
    interestPeriod: 'monthly' as const,
    installmentsCount: sandboxInstallments,
    amortizationSystem: 'sac' as const,
    startDate: '2026-01-01',
    additionalCosts: 0,
  };

  const pricePlanMock = {
    ...sacPlanMock,
    amortizationSystem: 'price' as const,
  };

  const sacSchedule = generateAmortizationSchedule(sacPlanMock);
  const priceSchedule = generateAmortizationSchedule(pricePlanMock);

  // Sum total payments in simulation
  const totSacRepaid = sacSchedule.reduce((acc, curr) => acc + curr.installmentValue, 0);
  const totPriceRepaid = priceSchedule.reduce((acc, curr) => acc + curr.installmentValue, 0);
  const diffInterest = totPriceRepaid - totSacRepaid;

  // Let's draw an SVG responsive graph representing Outstanding Balance (SAC vs Price)
  const maxVal = sandboxPrincipal;
  const padding = 40;
  const w = 500;
  const h = 240;

  // Render SVG points
  const getPoints = (schedule: typeof sacSchedule) => {
    const pointsStr: string[] = [];
    // Start at Month 0 (Outstanding = Principal)
    const startX = padding + 0;
    const startY = h - padding - ((sandboxPrincipal / maxVal) * (h - padding * 2));
    pointsStr.push(`${startX},${startY}`);

    schedule.forEach((inst, index) => {
      const stepX = ((index + 1) / sandboxInstallments) * (w - padding * 2) + padding;
      const stepY = h - padding - ((inst.outstandingBalance / maxVal) * (h - padding * 2));
      pointsStr.push(`${stepX},${stepY}`);
    });
    return pointsStr.join(' ');
  };

  const sacPoints = getPoints(sacSchedule);
  const pricePoints = getPoints(priceSchedule);

  return (
    <section className="space-y-8" id="analytics-section">
      {/* Sandbox Comparison Area */}
      <div className="bg-white rounded-xl border border-gray-100 shadow-xs p-6">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 mb-6">
          <div>
            <h3 className="text-lg font-bold text-gray-900 tracking-tight flex items-center gap-2">
              <BookOpen className={`w-5 h-5 ${theme.text}`} />
              Simulador Educativo: Sistema SAC vs. Sistema PRICE
            </h3>
            <p className="text-xs text-gray-500 mt-1">
              Compare as duas principais lógicas de amortização do mercado. Ajuste os valores abaixo para ver em tempo real qual alternativa economiza mais juros.
            </p>
          </div>
          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md text-xs font-semibold bg-indigo-50 text-indigo-700">
            <Sparkles className="w-3 h-3" />
            Sandbox de Aprendizado
          </span>
        </div>

        {/* Input variables */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6 bg-gray-50/50 p-4 rounded-xl border border-gray-100">
          <div>
            <label className="block text-xs font-semibold text-gray-500 uppercase tracking-wide mb-1.5">
              Valor Financiado ({config.currencySymbol})
            </label>
            <input
              type="range"
              min="10000"
              max="1000000"
              step="10000"
              value={sandboxPrincipal}
              onChange={(e) => setSandboxPrincipal(Number(e.target.value))}
              className="w-full accent-emerald-600 mb-1"
            />
            <div className="flex justify-between text-xs font-semibold text-gray-700">
              <span>{formatCurrency(sandboxPrincipal, config.currencySymbol, config.currencyPosition, 0)}</span>
              <span className="text-gray-400 font-normal">Máx: 1M</span>
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-gray-500 uppercase tracking-wide mb-1.5">
              Taxa de Juros Mensal (%)
            </label>
            <input
              type="range"
              min="0.5"
              max="5.0"
              step="0.1"
              value={sandboxRate}
              onChange={(e) => setSandboxRate(Number(e.target.value))}
              className="w-full accent-emerald-600 mb-1"
            />
            <div className="flex justify-between text-xs font-semibold text-gray-700">
              <span>{sandboxRate}% a.m.</span>
              <span className="text-gray-400 font-normal">Máx: 5%</span>
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-gray-500 uppercase tracking-wide mb-1.5">
              Prazo (Número de Parcelas)
            </label>
            <input
              type="range"
              min="3"
              max="60"
              step="1"
              value={sandboxInstallments}
              onChange={(e) => setSandboxInstallments(Number(e.target.value))}
              className="w-full accent-emerald-600 mb-1"
            />
            <div className="flex justify-between text-xs font-semibold text-gray-700">
              <span>{sandboxInstallments} parcelas</span>
              <span className="text-gray-400 font-normal">Máx: 60</span>
            </div>
          </div>
        </div>

        {/* Chart + Summary breakdown */}
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-center">
          {/* Comparison chart using clean responsive SVG */}
          <div className="lg:col-span-7 bg-white rounded-xl border border-gray-100 p-4 flex flex-col justify-center">
            <h4 className="text-xs font-semibold text-gray-700 mb-3 flex items-center justify-between">
              <span>Simulação: Curva de Decaimento do Saldo Devedor</span>
              <span className="text-xxs text-gray-400 italic">Eixo Y: Saldo | Eixo X: Meses</span>
            </h4>
            
            <div className="relative w-full aspect-[2/1] min-h-[220px]">
              <svg viewBox={`0 0 ${w} ${h}`} width="100%" height="100%" className="overflow-visible">
                {/* Horizontal grid lines */}
                {[0, 0.25, 0.5, 0.75, 1].map((ratio) => {
                  const y = h - padding - ratio * (h - padding * 2);
                  return (
                    <g key={ratio}>
                      <line
                        x1={padding}
                        y1={y}
                        x2={w - padding}
                        y2={y}
                        stroke="#f1f5f9"
                        strokeDasharray="4 4"
                        strokeWidth="1"
                      />
                      <text
                        x={padding - 8}
                        y={y + 4}
                        textAnchor="end"
                        className="text-[10px] font-mono fill-gray-400 font-medium"
                      >
                        {Math.round(ratio * 100)}%
                      </text>
                    </g>
                  );
                })}

                {/* X Axis grid lines */}
                {[0, 0.5, 1].map((ratio) => {
                  const x = padding + ratio * (w - padding * 2);
                  return (
                    <g key={ratio}>
                      <line
                        x1={x}
                        y1={padding}
                        x2={x}
                        y2={h - padding}
                        stroke="#f1f5f9"
                        strokeDasharray="4 4"
                        strokeWidth="1"
                      />
                      <text
                        x={x}
                        y={h - padding + 15}
                        textAnchor="middle"
                        className="text-[10px] font-mono fill-gray-400 font-medium"
                      >
                        Mês {Math.round(ratio * sandboxInstallments)}
                      </text>
                    </g>
                  );
                })}

                {/* Draw Price curves path (Slower initial amortization) */}
                <polyline
                  fill="none"
                  stroke="#ef4444"
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  points={pricePoints}
                  className="transition-all duration-500"
                />

                {/* Draw SAC curves path (Linear constant amortization) */}
                <polyline
                  fill="none"
                  stroke={theme.chartColor}
                  strokeWidth="2.5"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  points={sacPoints}
                  className="transition-all duration-500"
                />

                {/* Dynamic highlights on curves hover (Endpoints info) */}
                <circle cx={padding} cy={padding} r="4" fill="#64748b" />
                <circle
                  cx={w - padding}
                  cy={h - padding}
                  r="4"
                  fill="#64748b"
                />
              </svg>
            </div>

            {/* Legend indicators */}
            <div className="flex items-center justify-center gap-6 mt-4 pt-3 border-t border-gray-50 text-xs">
              <div className="flex items-center gap-2">
                <span className={`w-3 h-3 rounded-full ${theme.primary}`}></span>
                <span className="font-medium text-gray-700">Sistema SAC (Consumido: {formatCurrency(totSacRepaid, config.currencySymbol, config.currencyPosition, 0)})</span>
              </div>
              <div className="flex items-center gap-2">
                <span className="w-3 h-3 rounded-full bg-red-500"></span>
                <span className="font-medium text-gray-700">Sistema Price (Consumido: {formatCurrency(totPriceRepaid, config.currencySymbol, config.currencyPosition, 0)})</span>
              </div>
            </div>
          </div>

          {/* Sandbox summary explanations */}
          <div className="lg:col-span-5 space-y-4">
            <div className="bg-emerald-50/50 rounded-xl p-4 border border-emerald-100">
              <h5 className="text-xs font-semibold text-emerald-800 uppercase tracking-wide flex items-center gap-1.5 mb-2">
                <Sparkles className="w-3.5 h-3.5 text-emerald-600" />
                Vantagem Financeira Real
              </h5>
              <p className="text-sm text-gray-700 leading-relaxed">
                Ao financiar <strong>{formatCurrency(sandboxPrincipal, config.currencySymbol, config.currencyPosition, 0)}</strong> em SAC, você pagará um total de <strong>{formatCurrency(totSacRepaid - sandboxPrincipal, config.currencySymbol, config.currencyPosition, 0)}</strong> de juros. 
                Em PRICE, serão <strong>{formatCurrency(totPriceRepaid - sandboxPrincipal, config.currencySymbol, config.currencyPosition, 0)}</strong> de juros totais.
              </p>
              
              <div className="mt-4 pt-3 border-t border-emerald-200/50 flex items-center justify-between">
                <span className="text-xs font-medium text-emerald-800">Diferença economizada em SAC:</span>
                <span className="text-base font-bold text-emerald-700">
                  {formatCurrency(Math.abs(diffInterest), config.currencySymbol, config.currencyPosition, 2)}
                </span>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="p-3.5 bg-gray-50 rounded-lg border border-gray-100">
                <p className="font-bold text-gray-800 flex items-center gap-1">
                  Amortização SAC
                </p>
                <p className="text-gray-500 mt-1 leading-snug">
                  Parcelas decrescentes. A amortização do saldo devedor é fixa (<strong>{formatCurrency(sandboxPrincipal / sandboxInstallments, config.currencySymbol, config.currencyPosition, 0)}/mês</strong>). Menos juros no final.
                </p>
              </div>

              <div className="p-3.5 bg-gray-50 rounded-lg border border-gray-100">
                <p className="font-bold text-gray-800 flex items-center gap-1">
                  Amortização Price
                </p>
                <p className="text-gray-500 mt-1 leading-snug">
                  Parcelas rigorosamente iguais (<strong>{formatCurrency(priceSchedule[0]?.installmentValue || 0, config.currencySymbol, config.currencyPosition, 0)}</strong>). Maior valor em juros, mas suaviza o fluxo inicial.
                </p>
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Corporate store limits analysis */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* Store credit utilization chart */}
        <div className="bg-white rounded-xl border border-gray-100 p-6 shadow-xs">
          <h3 className="text-sm font-bold text-gray-900 uppercase tracking-wider flex items-center gap-2 mb-4">
            <BarChart3 className={`w-4 h-4 ${theme.text}`} />
            Limites de Crédito Ocupados por Loja
          </h3>
          
          <div className="space-y-4">
            {stores.map((st) => {
              // Calculate total principal of active plans for this store
              const committed = plans
                .filter(p => p.storeId === st.id)
                .reduce((s, curr) => s + curr.principal, 0);

              const percent = Math.round((committed / st.creditLimit) * 100);
              const cappedPercent = Math.min(100, percent);

              return (
                <div key={st.id} className="space-y-1.5" id={`store-limit-meter-${st.id}`}>
                  <div className="flex justify-between items-center text-xs">
                    <span className="font-semibold text-gray-800 leading-tight">{st.name}</span>
                    <span className="font-mono text-gray-500">
                      {formatCurrency(committed, config.currencySymbol, config.currencyPosition, 0)} / 
                      <strong> {formatCurrency(st.creditLimit, config.currencySymbol, config.currencyPosition, 0)}</strong> 
                      {` (${percent}%)`}
                    </span>
                  </div>
                  
                  {/* Visual limit bar */}
                  <div className="w-full bg-gray-100 h-2.5 rounded-full overflow-hidden flex">
                    <div
                      className={`h-full rounded-full transition-all duration-500 ${percent > 90 ? 'bg-red-500' : percent > 60 ? 'bg-amber-500' : theme.accent}`}
                      style={{ width: `${cappedPercent}%` }}
                    />
                  </div>
                </div>
              );
            })}

            {stores.length === 0 && (
              <div className="text-center py-6 text-xs text-gray-400">
                Nenhuma loja cadastrada para exibir limite de crédito.
              </div>
            )}
          </div>
        </div>

        {/* Global Financial Agreements Overview */}
        <div className="bg-white rounded-xl border border-gray-100 p-6 shadow-xs flex flex-col justify-between">
          <div>
            <h3 className="text-sm font-bold text-gray-900 uppercase tracking-wider flex items-center gap-2 mb-4">
              <Receipt className={`w-4 h-4 ${theme.text}`} />
              Composição de Juros Ativos
            </h3>

            <div className="space-y-3.5">
              {plans.map((p) => {
                const isPaidArray = paidStates[p.id] || [];
                const schedule = generateAmortizationSchedule(p);
                const totalInterest = schedule.reduce((sum, current) => sum + current.interestPortion, 0);
                const paidCount = isPaidArray.filter(Boolean).length;
                const totalInstallments = p.installmentsCount;

                return (
                  <div key={p.id} className="flex justify-between items-center text-xs p-2.5 bg-gray-50/50 rounded-lg" id={`composicao-juros-${p.id}`}>
                    <div>
                      <h4 className="font-bold text-gray-800 leading-tight">{p.title}</h4>
                      <p className="text-xxs text-gray-400 mt-0.5">
                        {p.amortizationSystem.toUpperCase()} • {paidCount}/{totalInstallments} parcelas quitadas
                      </p>
                    </div>
                    <div className="text-right">
                      <p className="font-semibold text-gray-800">
                        Juros: {formatCurrency(totalInterest, config.currencySymbol, config.currencyPosition, 0)}
                      </p>
                      <p className="text-xxs text-gray-500">
                        Taxa: {p.interestRate}% ({p.interestPeriod === 'monthly' ? 'a.m.' : 'a.a.'})
                      </p>
                    </div>
                  </div>
                );
              })}

              {plans.length === 0 && (
                <div className="text-center py-6 text-xs text-gray-400">
                  Nenhum financiamento cadastrado.
                </div>
              )}
            </div>
          </div>

          {plans.length > 0 && (
            <div className="mt-4 pt-3 border-t border-gray-50 flex justify-between items-center text-xs text-gray-500 font-mono">
              <span>Total de Acordos Ativos:</span>
              <span className="font-bold text-gray-800">{plans.length} contratos</span>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}
