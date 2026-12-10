import React, { useState, useRef } from 'react';
import { Capacitor } from '@capacitor/core';
import { Filesystem, Directory, Encoding } from '@capacitor/filesystem';
import { Share } from '@capacitor/share';
import { Landmark, Calendar, Percent, CheckSquare, Square, Trash2, Printer, ChevronDown, ChevronRight, FileText, CheckCircle2, AlertCircle } from 'lucide-react';
import { AppConfig, Store, FinancingPlan, InstallmentPayment } from '../types';
import { generateAmortizationSchedule, formatCurrency } from '../utils/finance';
import { ThemeStyle } from '../utils/theme';

interface AmortizationDetailsProps {
  config: AppConfig;
  stores: Store[];
  plans: FinancingPlan[];
  paidStates: Record<string, boolean[]>;
  onToggleInstallmentPaid: (planId: string, installmentIndex: number) => void;
  onDeletePlan: (planId: string) => void;
  theme: ThemeStyle;
  selectedStoreFilter: string | null;
}

export default function AmortizationDetails({
  config,
  stores,
  plans,
  paidStates,
  onToggleInstallmentPaid,
  onDeletePlan,
  theme,
  selectedStoreFilter,
}: AmortizationDetailsProps) {
  const [expandedPlanId, setExpandedPlanId] = useState<string | null>(null);
  const [report, setReport] = useState<{ html: string; fileName: string } | null>(null);
  const iframeRef = useRef<HTMLIFrameElement>(null);
  const isNative = Capacitor.isNativePlatform();

  // Filter plans based on store filters
  const filteredPlans = selectedStoreFilter
    ? plans.filter((p) => p.storeId === selectedStoreFilter)
    : plans;

  const toggleExpand = (planId: string) => {
    if (expandedPlanId === planId) {
      setExpandedPlanId(null);
    } else {
      setExpandedPlanId(planId);
    }
  };

  const handleDelete = (planId: string, title: string) => {
    if (confirm(`Tem certeza de que deseja excluir o financiamento "${title}"? Todos os relatórios e histórico de pagamentos serão apagados.`)) {
      onDeletePlan(planId);
      if (expandedPlanId === planId) {
        setExpandedPlanId(null);
      }
    }
  };

  const handlePrint = (plan: FinancingPlan, schedule: InstallmentPayment[]) => {
    const storeName = stores.find((s) => s.id === plan.storeId)?.name || 'Loja Conveniada';

    // Compose a beautiful print-friendly html
    const htmlContent = `
      <html>
        <head>
          <title>Planilha de Financiamento - ${plan.title}</title>
          <style>
            body { font-family: 'Helvetica Neue', Helvetica, Arial, sans-serif; color: #333; padding: 30px; line-height: 1.5; }
            .header { border-bottom: 2px solid #ccc; padding-bottom: 15px; margin-bottom: 25px; }
            .title { margin: 0; font-size: 24px; font-weight: bold; }
            .store-info { color: #666; font-size: 14px; margin-top: 5px; }
            .grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 15px; margin-bottom: 30px; }
            .kpi-card { background: #f9f9f9; border: 1px solid #eee; padding: 12px; rounded: 6px; }
            .kpi-label { font-size: 10px; text-transform: uppercase; color: #888; font-weight: bold; }
            .kpi-value { font-size: 16px; font-weight: bold; margin-top: 4px; }
            table { width: 100%; border-collapse: collapse; margin-top: 20px; font-size: 12px; }
            th { background: #f5f5f5; border-bottom: 2px solid #ddd; padding: 10px; font-weight: bold; text-align: left; }
            td { border-bottom: 1px solid #eee; padding: 10px; }
            .text-right { text-align: right; }
            .font-mono { font-family: monospace; }
            .badge { display: inline-block; padding: 2px 6px; border-radius: 4px; font-size: 10px; font-weight: bold; }
            .badge-price { background: #fee2e2; color: #991b1b; }
            .badge-sac { background: #d1fae5; color: #065f46; }
            @media print {
              .no-print { display: none; }
            }
          </style>
        </head>
        <body>
          <div class="header">
            <div class="title">${plan.title}</div>
            <div class="store-info">Loja Vinculada: <strong>${storeName}</strong> • Data do Contrato: ${plan.startDate.split('-').reverse().join('/')}</div>
          </div>
          
          <div class="grid">
            <div class="kpi-card">
              <div class="kpi-label">VALOR PRINCIPAL</div>
              <div class="kpi-value">${formatCurrency(plan.principal, config.currencySymbol, config.currencyPosition)}</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">TAXA DE JUROS</div>
              <div class="kpi-value">${plan.interestRate}% ${plan.interestPeriod === 'monthly' ? 'a.m.' : 'a.a.'}</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">SISTEMA</div>
              <div class="kpi-value">${plan.amortizationSystem.toUpperCase()}</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">PARCELAS</div>
              <div class="kpi-value">${plan.installmentsCount} meses</div>
            </div>
          </div>

          <h3>Cronograma de Amortização dos Pagamentos</h3>
          <table>
            <thead>
              <tr>
                <th>Nº Parcela</th>
                <th>Vencimento</th>
                <th class="text-right">Amortização</th>
                <th class="text-right">Juros</th>
                <th class="text-right">Valor Parcela</th>
                <th class="text-right">Saldo Devedor Restante</th>
              </tr>
            </thead>
            <tbody>
              ${schedule.map(row => `
                <tr>
                  <td class="font-mono">${row.installmentNumber}</td>
                  <td>${row.dueDate.split('-').reverse().join('/')}</td>
                  <td class="text-right font-mono">${formatCurrency(row.amortizationPortion, config.currencySymbol, config.currencyPosition)}</td>
                  <td class="text-right font-mono">${formatCurrency(row.interestPortion, config.currencySymbol, config.currencyPosition)}</td>
                  <td class="text-right font-mono" style="font-weight: bold;">${formatCurrency(row.installmentValue, config.currencySymbol, config.currencyPosition)}</td>
                  <td class="text-right font-mono" style="color: #666;">${formatCurrency(row.outstandingBalance, config.currencySymbol, config.currencyPosition)}</td>
                </tr>
              `).join('')}
            </tbody>
          </table>
        </body>
      </html>
    `;

    setReport({ html: htmlContent, fileName: `relatorio-${plan.id}.html` });
  };

  const closeReport = () => setReport(null);

  const printReport = () => {
    iframeRef.current?.contentWindow?.print();
  };

  const shareReport = async () => {
    if (!report) return;
    try {
      const written = await Filesystem.writeFile({
        path: report.fileName,
        data: report.html,
        directory: Directory.Cache,
        encoding: Encoding.UTF8,
      });
      await Share.share({ title: 'Relatório de financiamento', url: written.uri });
    } catch (err) {
      console.error(err);
    }
  };

  return (
    <section className="space-y-6" id="agreements-section">
      <div>
        <h3 className="text-xl font-bold text-gray-900 tracking-tight flex items-center gap-2">
          <FileText className={`w-5 h-5 ${theme.text}`} />
          Controle de Financiamentos Ativos
        </h3>
        <p className="text-xs text-gray-500 mt-1">
          Acompanhe, audite e dê baixa em parcelas pagas dos seus financiamentos industriais ou de capital de giro de forma individualizada.
        </p>
      </div>

      <div className="space-y-4" id="agreements-accordion-list">
        {filteredPlans.map((plan) => {
          const store = stores.find((s) => s.id === plan.storeId);
          // Generate actual table
          const schedule = generateAmortizationSchedule(plan);
          const isPaidArray = paidStates[plan.id] || [];
          
          // Payments summaries
          const totalPaidCount = isPaidArray.filter(Boolean).length;
          const totalInstallmentsCount = plan.installmentsCount;
          const percentCompleted = totalInstallmentsCount > 0 
            ? Math.round((totalPaidCount / totalInstallmentsCount) * 100)
            : 0;

          const isExpanded = expandedPlanId === plan.id;

          // Calculate total interest
          const totalInterests = schedule.reduce((sum, curr) => sum + curr.interestPortion, 0);
          const totalRequiredPayment = plan.principal + plan.additionalCosts + totalInterests;

          return (
            <div
              key={plan.id}
              id={`plan-accordion-${plan.id}`}
              className="bg-white border border-gray-100 rounded-xl overflow-hidden shadow-xs hover:border-gray-200 transition"
            >
              {/* Accordion Header bar */}
              <div
                onClick={() => toggleExpand(plan.id)}
                className="p-5 flex flex-col md:flex-row md:items-center justify-between gap-4 cursor-pointer hover:bg-slate-50/50 transition select-none"
              >
                <div className="flex items-start gap-3.5">
                  <div className={`p-2.5 rounded-lg shrink-0 ${plan.amortizationSystem === 'sac' ? 'bg-emerald-50 text-emerald-600' : 'bg-rose-50 text-rose-500'}`}>
                    <Landmark className="w-5 h-5" />
                  </div>
                  <div>
                    <h4 className="text-sm font-bold text-gray-900 leading-tight">
                      {plan.title}
                    </h4>
                    <p className="text-xxs text-gray-400 mt-0.5 flex items-center gap-1">
                      <span className="font-semibold text-gray-600">{store?.name || 'Loja Excluída'}</span>
                      <span>•</span>
                      <span>Cadastrado em {plan.createdAt.split('-').reverse().join('/')}</span>
                    </p>
                  </div>
                </div>

                {/* Info row */}
                <div className="flex flex-wrap items-center gap-3 text-xs">
                  {/* System tag badge */}
                  <span className={`inline-flex items-center px-2 py-0.5 rounded-md text-[10px] font-bold uppercase font-mono tracking-wide ${plan.amortizationSystem === 'sac' ? 'bg-emerald-100 text-emerald-800' : 'bg-red-100 text-red-800'}`}>
                    {plan.amortizationSystem.toUpperCase()}
                  </span>

                  {/* Pricing brief */}
                  <div className="text-right shrink-0">
                    <p className="font-bold text-gray-800 font-mono">
                      {formatCurrency(plan.principal, config.currencySymbol, config.currencyPosition, 0)}
                    </p>
                    <p className="text-xxs text-gray-400">
                      Juros de {plan.interestRate}% ({plan.interestPeriod === 'monthly' ? 'a.m.' : 'a.a.'})
                    </p>
                  </div>

                  {/* Progress Ring / Percentage gauge helper */}
                  <div className="flex items-center gap-2 pl-3 border-l border-gray-100 shrink-0">
                    <div className="w-12 bg-gray-100 h-2 rounded-full overflow-hidden">
                      <div
                        className={`h-full rounded-full ${percentCompleted === 100 ? 'bg-emerald-500' : theme.accent}`}
                        style={{ width: `${percentCompleted}%` }}
                      />
                    </div>
                    <div>
                      <span className="text-[10px] font-bold text-gray-800">{percentCompleted}%</span>
                      <span className="text-xxs text-gray-400 block font-mono">{totalPaidCount}/{totalInstallmentsCount} parc.</span>
                    </div>
                  </div>

                  {/* Chevron trigger */}
                  <div className="text-gray-400 pl-2">
                    {isExpanded ? (
                      <ChevronDown className="w-4 h-4 text-gray-700 animate-bounce" />
                    ) : (
                      <ChevronRight className="w-4 h-4" />
                    )}
                  </div>
                </div>
              </div>

              {/* Accordion Expand Body */}
              {isExpanded && (
                <div className="px-6 pb-6 pt-2 border-t border-gray-50 bg-gray-50/25">
                  {/* Contract notes & action drawer */}
                  <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-start py-4 border-b border-gray-100 mb-5">
                    {/* Notes item description */}
                    <div className="md:col-span-8 text-xs leading-relaxed text-gray-600">
                      <p className="font-bold text-gray-750 uppercase tracking-wider text-[10px] mb-1">Observações do Financiamento</p>
                      <p className="italic text-gray-500">
                        {plan.notes || 'Nenhuma observação cadastrada para este contrato comercial.'}
                      </p>
                      {plan.additionalCosts > 0 && (
                        <p className="mt-2 text-xxs text-slate-500">
                          * Taxas administrativas de abertura de limite (TAC/Tarifas) somaram o valor de <strong>{formatCurrency(plan.additionalCosts, config.currencySymbol, config.currencyPosition)}</strong> pago no ato.
                        </p>
                      )}
                    </div>

                    {/* Quick export tools */}
                    <div className="md:col-span-4 flex justify-end gap-2 shrink-0">
                      <button
                        onClick={() => handlePrint(plan, schedule)}
                        className="p-2 text-xs font-semibold rounded-lg bg-white border border-gray-200 text-gray-700 hover:bg-gray-100 transition shadow-xs flex items-center gap-1.5 cursor-pointer"
                      >
                        <Printer className="w-3.5 h-3.5 text-gray-400" />
                        Imprimir / PDF
                      </button>

                      <button
                        onClick={() => handleDelete(plan.id, plan.title)}
                        className="p-2 text-xs font-semibold rounded-lg bg-red-50 hover:bg-red-100/50 text-red-700 border border-red-100 transition shrink-0 flex items-center gap-1.5 cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5 text-red-500" />
                        Excluir Contrato
                      </button>
                    </div>
                  </div>

                  {/* Interactive Installments Check List */}
                  <div className="text-xs font-bold text-gray-500 uppercase tracking-widest text-[10px] mb-3 flex justify-between items-center">
                    <span>Lista Detalhada de Parcelas Ativas</span>
                    <span className="text-xxs text-gray-400 italic normal-case">Clique no quadrado para marcar como Paga (✓)</span>
                  </div>

                  <div className="overflow-x-auto rounded-xl border border-gray-150 bg-white shadow-xxs">
                    <table className="w-full text-left border-collapse text-xs">
                      <thead className="bg-gray-50 text-gray-400 uppercase font-mono text-[10px] border-b border-gray-150 z-10">
                        <tr>
                          <th className="py-2.5 px-4 font-semibold text-center w-12">Quitada?</th>
                          <th className="py-2.5 px-3 font-semibold text-center w-12">Nº</th>
                          <th className="py-2.5 px-3 font-semibold flex items-center gap-1.5">
                            <Calendar className="w-3.5 h-3.5 text-gray-400" />
                            Data Vencimento
                          </th>
                          <th className="py-2.5 px-3 font-semibold text-right">Amortização Principal</th>
                          <th className="py-2.5 px-3 font-semibold text-right flex-row-reverse flex items-center gap-1">
                            <Percent className="w-3 h-3 text-gray-400" />
                            Juros (i)
                          </th>
                          <th className="py-2.5 px-3 font-semibold text-right text-gray-700">Valor Parcela</th>
                          <th className="py-2.5 px-3 font-semibold text-right font-mono text-gray-400">Saldo Restante</th>
                        </tr>
                      </thead>
                      <tbody>
                        {schedule.map((row, index) => {
                          const isPaid = isPaidArray[index] || false;
                          return (
                            <tr
                              key={row.installmentNumber}
                              onClick={() => onToggleInstallmentPaid(plan.id, index)}
                              className={`border-b border-gray-100 hover:bg-slate-50 cursor-pointer transition ${isPaid ? 'bg-emerald-50/20 text-gray-500 line-through decoration-gray-300' : 'text-gray-700'}`}
                            >
                              {/* Paid checkbox trigger */}
                              <td className="py-3 px-4 text-center">
                                <button
                                  type="button"
                                  className="mx-auto flex justify-center text-center focus:outline-none cursor-pointer"
                                  onClick={(e) => {
                                    e.stopPropagation(); // Avoid double toggling
                                    onToggleInstallmentPaid(plan.id, index);
                                  }}
                                  id={`install-check-${plan.id}-${index}`}
                                >
                                  {isPaid ? (
                                    <CheckSquare className="w-5 h-5 text-emerald-600 shrink-0 hover:scale-105 transition" />
                                  ) : (
                                    <Square className="w-5 h-5 text-gray-300 shrink-0 hover:text-gray-400 hover:scale-105 transition" />
                                  )}
                                </button>
                              </td>

                              <td className="py-3 px-3 text-center font-mono font-bold text-gray-400">
                                {row.installmentNumber}
                              </td>

                              <td className="py-3 px-3 font-mono font-semibold">
                                {row.dueDate.split('-').reverse().join('/')}
                                {!isPaid && new Date(row.dueDate) < new Date() && (
                                  <span className="ml-2 text-[9px] font-bold px-1.5 py-0.5 rounded-full bg-amber-50 text-amber-700 border border-amber-100">
                                    Vencida
                                  </span>
                                )}
                              </td>

                              <td className={`py-3 px-3 text-right font-mono ${isPaid ? 'text-gray-400' : 'text-gray-600'}`}>
                                {formatCurrency(row.amortizationPortion, config.currencySymbol, config.currencyPosition)}
                              </td>

                              <td className={`py-3 px-3 text-right font-mono ${isPaid ? 'text-gray-400' : 'text-gray-650'}`}>
                                {formatCurrency(row.interestPortion, config.currencySymbol, config.currencyPosition)}
                              </td>

                              <td className={`py-3 px-3 text-right font-mono font-bold ${isPaid ? 'text-emerald-700/60' : 'text-gray-800'}`}>
                                {formatCurrency(row.installmentValue, config.currencySymbol, config.currencyPosition)}
                              </td>

                              <td className="py-3 px-3 text-right font-mono text-[11px] text-gray-450">
                                {formatCurrency(row.outstandingBalance, config.currencySymbol, config.currencyPosition)}
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          );
        })}

        {filteredPlans.length === 0 && (
          <div className="bg-white border border-dashed border-gray-250 rounded-xl py-12 text-center text-sm text-gray-400 flex flex-col items-center justify-center gap-2">
            <AlertCircle className="w-9 h-9 text-gray-300" />
            <span>Nenhum financiamento cadastrado {selectedStoreFilter ? 'para esta loja ' : ''}atualmente.</span>
            <p className="text-xs text-gray-400 scale-95">Preencha e envie o formulário do Simulador acima para registrar novos acordos comerciais!</p>
          </div>
        )}
      </div>
      {report && (
        <div className="fixed inset-0 z-[100] flex flex-col bg-white" style={{ paddingTop: 'env(safe-area-inset-top)', paddingBottom: 'env(safe-area-inset-bottom)' }}>
          <div className="flex items-center justify-between gap-2 border-b border-gray-200 px-4 py-3">
            <button onClick={closeReport} className="rounded-lg border border-gray-300 px-3 py-2 text-sm font-semibold text-gray-700">
              Fechar
            </button>
            {isNative ? (
              <button onClick={shareReport} className="rounded-lg bg-emerald-600 px-3 py-2 text-sm font-semibold text-white">
                Compartilhar / Salvar
              </button>
            ) : (
              <button onClick={printReport} className="rounded-lg bg-emerald-600 px-3 py-2 text-sm font-semibold text-white">
                Imprimir
              </button>
            )}
          </div>
          <iframe ref={iframeRef} title="Relatório" srcDoc={report.html} className="flex-1 w-full border-0" />
        </div>
      )}
    </section>
  );
}
