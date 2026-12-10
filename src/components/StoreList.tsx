import React, { useState } from 'react';
import { Building2, Plus, Phone, User, Landmark, HelpCircle, X, Check, Edit2, Trash2, ShieldAlert } from 'lucide-react';
import { AppConfig, Store, FinancingPlan } from '../types';
import { formatCurrency } from '../utils/finance';
import { ThemeStyle } from '../utils/theme';

interface StoreListProps {
  config: AppConfig;
  stores: Store[];
  plans: FinancingPlan[];
  onAddStore: (store: Store) => void;
  onEditStore: (store: Store) => void;
  onDeleteStore: (storeId: string) => void;
  theme: ThemeStyle;
  onSelectStoreFilter: (storeId: string | null) => void;
  selectedStoreFilter: string | null;
}

export default function StoreList({
  config,
  stores,
  plans,
  onAddStore,
  onEditStore,
  onDeleteStore,
  theme,
  onSelectStoreFilter,
  selectedStoreFilter,
}: StoreListProps) {
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingStore, setEditingStore] = useState<Store | null>(null);

  // Form states
  const [name, setName] = useState('');
  const [segment, setSegment] = useState('');
  const [location, setLocation] = useState('');
  const [creditLimit, setCreditLimit] = useState<number>(200000);
  const [contactPerson, setContactPerson] = useState('');
  const [phone, setPhone] = useState('');
  const [notes, setNotes] = useState('');
  
  // Validation state
  const [errorMsg, setErrorMsg] = useState('');

  const openAddForm = () => {
    setEditingStore(null);
    setName('');
    setSegment('Varejo Geral');
    setLocation('');
    setCreditLimit(200000);
    setContactPerson('');
    setPhone('');
    setNotes('');
    setErrorMsg('');
    setIsFormOpen(true);
  };

  const openEditForm = (st: Store) => {
    setEditingStore(st);
    setName(st.name);
    setSegment(st.segment);
    setLocation(st.location);
    setCreditLimit(st.creditLimit);
    setContactPerson(st.contactPerson);
    setPhone(st.phone);
    setNotes(st.notes || '');
    setErrorMsg('');
    setIsFormOpen(true);
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) {
      setErrorMsg('O nome da loja é obrigatório.');
      return;
    }
    if (creditLimit <= 0) {
      setErrorMsg('O limite de crédito precisa ser superior a zero.');
      return;
    }

    const storeData: Store = {
      id: editingStore ? editingStore.id : `store-${Date.now()}`,
      name: name.trim(),
      segment: segment.trim() || 'Varejo Geral',
      location: location.trim(),
      creditLimit: Number(creditLimit),
      contactPerson: contactPerson.trim(),
      phone: phone.trim(),
      notes: notes.trim(),
      createdAt: editingStore ? editingStore.createdAt : new Date().toISOString().split('T')[0]
    };

    if (editingStore) {
      onEditStore(storeData);
    } else {
      onAddStore(storeData);
    }

    setIsFormOpen(false);
  };

  const handleDelete = (storeId: string) => {
    // Check if store has associated financing plans
    const hasPlans = plans.some(p => p.storeId === storeId);
    if (hasPlans) {
      alert('Esta loja possui financiamentos vinculados. Remova os financiamentos antes de excluir a loja.');
      return;
    }

    if (confirm('Tem certeza de que deseja remover esta loja?')) {
      onDeleteStore(storeId);
      if (selectedStoreFilter === storeId) {
        onSelectStoreFilter(null);
      }
    }
  };

  return (
    <section className="space-y-6" id="stores-section">
      <div className="flex items-center justify-between">
        <div>
          <h3 className="text-xl font-bold text-gray-900 tracking-tight flex items-center gap-2">
            <Building2 className={`w-5 h-5 ${theme.text}`} />
            Perfis de Lojas Conveniadas
          </h3>
          <p className="text-xs text-gray-500 mt-1">
            Cada loja possui um cadastro centralizado, limite de crédito global e acompanhamento de dívida acumulada.
          </p>
        </div>

        <button
          onClick={openAddForm}
          id="add-store-btn"
          className={`cursor-pointer inline-flex items-center gap-2 px-3.5 py-2 text-xs font-semibold text-white rounded-lg shadow-sm transition ${theme.primary} ${theme.hover} focus:outline-none focus:ring-2 ${theme.focusRingOnly}`}
        >
          <Plus className="w-4 h-4" />
          Cadastrar Nova Loja
        </button>
      </div>

      {/* Store Quick filter bar */}
      <div className="flex items-center gap-2 overflow-x-auto pb-1" id="store-filters-container">
        <span className="text-xs font-semibold text-gray-400 shrink-0 font-mono">Filtrar Ativos por:</span>
        <button
          onClick={() => onSelectStoreFilter(null)}
          className={`cursor-pointer px-3 py-1.5 text-xs font-semibold rounded-full transition shrink-0 ${!selectedStoreFilter ? `${theme.primary} text-white shadow-xs` : 'bg-gray-100 text-gray-600 hover:bg-gray-200'}`}
        >
          Todas as Lojas
        </button>
        {stores.map(st => (
          <button
            key={st.id}
            onClick={() => onSelectStoreFilter(st.id)}
            className={`cursor-pointer px-3 py-1.5 text-xs font-semibold rounded-full transition shrink-0 ${selectedStoreFilter === st.id ? `${theme.primary} text-white shadow-xs` : 'bg-gray-100 text-gray-600 hover:bg-gray-200'}`}
          >
            {st.name}
          </button>
        ))}
      </div>

      {/* Form Overlay (Drawers / Popups style) */}
      {isFormOpen && (
        <div className="fixed inset-0 bg-gray-900/60 backdrop-blur-xs flex items-center justify-center z-50 p-4" id="store-form-overlay">
          <div className="bg-white rounded-xl shadow-xl border border-gray-100 w-full max-w-lg overflow-hidden animate-in fade-in zoom-in-95 duration-250">
            <div className={`p-4 text-white flex items-center justify-between ${theme.primary}`}>
              <h4 className="font-bold flex items-center gap-2 text-sm uppercase tracking-wider">
                <Landmark className="w-4.5 h-4.5" />
                {editingStore ? 'Editar Loja Cadastrada' : 'Cadastrar Nova Loja'}
              </h4>
              <button
                onClick={() => setIsFormOpen(false)}
                className="text-white/80 hover:text-white transition cursor-pointer p-1"
                title="Fechar"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="p-6 space-y-4">
              {errorMsg && (
                <div className="bg-rose-50 border border-rose-200 text-rose-800 text-xs px-3.5 py-2.5 rounded-lg flex items-center gap-2 animate-pulse">
                  <ShieldAlert className="w-4.5 h-4.5 text-rose-600 shrink-0" />
                  <span>{errorMsg}</span>
                </div>
              )}

              {/* Store details */}
              <div className="grid grid-cols-2 gap-4">
                <div className="col-span-2 space-y-1">
                  <label className="block text-xs font-semibold text-gray-700">Nome da Loja / Razão Social</label>
                  <input
                    type="text"
                    value={name}
                    id="form-store-name"
                    placeholder="Ex: Supermercado Estrela Ltda"
                    onChange={(e) => setName(e.target.value)}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>

                <div className="space-y-1">
                  <label className="block text-xs font-semibold text-gray-700">Segmento de Vendas</label>
                  <input
                    type="text"
                    value={segment}
                    id="form-store-segment"
                    placeholder="Ex: Alimentos, Moda, Eletrônicos"
                    onChange={(e) => setSegment(e.target.value)}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>

                <div className="space-y-1">
                  <label className="block text-xs font-semibold text-gray-700">Limite de Crédito ({config.currencySymbol})</label>
                  <input
                    type="number"
                    value={creditLimit}
                    id="form-store-limit"
                    onChange={(e) => setCreditLimit(Number(e.target.value))}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>
              </div>

              {/* Contact info */}
              <div className="grid grid-cols-2 gap-4 pt-2 border-t border-gray-50">
                <div className="space-y-1">
                  <label className="block text-xs font-semibold text-gray-700 flex items-center gap-1">
                    <User className="w-3.5 h-3.5 text-gray-400" />
                    Responsável / Contato
                  </label>
                  <input
                    type="text"
                    value={contactPerson}
                    id="form-store-contact"
                    placeholder="Ex: João Silva"
                    onChange={(e) => setContactPerson(e.target.value)}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>

                <div className="space-y-1">
                  <label className="block text-xs font-semibold text-gray-700 flex items-center gap-1">
                    <Phone className="w-3.5 h-3.5 text-gray-400" />
                    Telefone Comercial
                  </label>
                  <input
                    type="text"
                    value={phone}
                    id="form-store-phone"
                    placeholder="Ex: (11) 98888-7777"
                    onChange={(e) => setPhone(e.target.value)}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>

                <div className="col-span-2 space-y-1">
                  <label className="block text-xs font-semibold text-gray-700">Localização / Endereço</label>
                  <input
                    type="text"
                    value={location}
                    id="form-store-location"
                    placeholder="Ex: Av. Cabral, 100 - Curitiba"
                    onChange={(e) => setLocation(e.target.value)}
                    className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                  />
                </div>
              </div>

              {/* Notes */}
              <div className="space-y-1">
                <label className="block text-xs font-semibold text-gray-700">Observações adicionais</label>
                <textarea
                  value={notes}
                  id="form-store-notes"
                  rows={2}
                  placeholder="Particularidades do convênio ou histórico bancário..."
                  onChange={(e) => setNotes(e.target.value)}
                  className="w-full text-sm border border-gray-200 rounded-lg p-2.5 bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500 transition"
                />
              </div>

              {/* Actions buttons */}
              <div className="flex items-center justify-end gap-3 pt-3 border-t border-gray-100">
                <button
                  type="button"
                  onClick={() => setIsFormOpen(false)}
                  className="px-4 py-2 text-xs font-bold text-gray-500 hover:text-gray-700 rounded-lg cursor-pointer"
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  id="store-form-submit-btn"
                  className={`px-4 py-2 text-xs font-bold text-white rounded-lg cursor-pointer ${theme.primary} ${theme.hover} transition`}
                >
                  Confirmar Dados
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Grid rendering Stores list */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-6" id="stores-grid">
        {stores.map((st) => {
          // Find associated plans and sum totals
          const storePlans = plans.filter((p) => p.storeId === st.id);
          const totalCommitted = storePlans.reduce((sum, current) => sum + current.principal, 0);
          const remainingLimit = st.creditLimit - totalCommitted;
          const percentageCommitted = Math.max(0, Math.min(100, Math.round((totalCommitted / st.creditLimit) * 100)));

          return (
            <div
              key={st.id}
              id={`store-card-${st.id}`}
              className={`bg-white rounded-xl border p-5 shadow-xs transition hover:shadow-md relative overflow-hidden flex flex-col justify-between ${selectedStoreFilter === st.id ? `ring-2 ${theme.border} scale-102` : 'border-gray-100'}`}
            >
              <div>
                {/* Header section with badge */}
                <div className="flex items-start justify-between gap-2 mb-3">
                  <div className="max-w-[70%]">
                    <span className="inline-block px-2 py-0.5 rounded-md text-[10px] font-bold bg-gray-100 text-gray-500 font-sans tracking-wide uppercase shrink-0">
                      {st.segment}
                    </span>
                    <h4 className="text-base font-bold text-gray-900 mt-1 truncate leading-tight tracking-tight">
                      {st.name}
                    </h4>
                  </div>
                  <div className="flex items-center gap-1 text-gray-400 shrink-0">
                    <button
                      onClick={() => openEditForm(st)}
                      title="Editar Loja"
                      className="p-1.5 hover:text-gray-700 hover:bg-gray-100 rounded-md transition cursor-pointer"
                    >
                      <Edit2 className="w-3.5 h-3.5" />
                    </button>
                    <button
                      onClick={() => handleDelete(st.id)}
                      title="Excluir Loja"
                      className="p-1.5 hover:text-red-600 hover:bg-red-50 rounded-md transition cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>

                {/* Local address */}
                {st.location && (
                  <p className="text-xxs text-gray-400 italic mb-4 truncate">
                    {st.location}
                  </p>
                )}

                {/* Main limit block */}
                <div className="space-y-2 mb-4">
                  <div className="flex justify-between items-center text-xs">
                    <span className="text-gray-400 font-medium">Limite Comprometido:</span>
                    <span className="font-bold text-gray-800 font-mono">
                      {percentageCommitted}%
                    </span>
                  </div>

                  {/* Horizontal visual indicator bar */}
                  <div className="w-full bg-gray-100 h-2 rounded-full overflow-hidden">
                    <div
                      className={`h-full rounded-full transition-all duration-300 ${percentageCommitted > 90 ? 'bg-rose-500' : percentageCommitted > 65 ? 'bg-amber-500' : theme.accent}`}
                      style={{ width: `${percentageCommitted}%` }}
                    />
                  </div>
                </div>

                {/* Financial overview breakdown */}
                <div className="grid grid-cols-2 gap-3 pb-4 mb-4 border-b border-gray-50 text-xs">
                  <div>
                    <span className="text-[10px] text-gray-400 font-mono block">LIMITE TOTAL</span>
                    <span className="font-bold text-gray-700">
                      {formatCurrency(st.creditLimit, config.currencySymbol, config.currencyPosition, 0)}
                    </span>
                  </div>
                  <div>
                    <span className="text-[10px] text-gray-400 font-mono block">LIMITE LIVRE</span>
                    <span className={`font-bold ${remainingLimit < 0 ? 'text-red-500 font-semibold' : 'text-emerald-700'}`}>
                      {formatCurrency(remainingLimit, config.currencySymbol, config.currencyPosition, 0)}
                    </span>
                  </div>
                </div>
              </div>

              {/* Card Footer controls */}
              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs text-gray-500">
                  <span className="flex items-center gap-1.5 font-medium">
                    <User className="w-3.5 h-3.5 text-gray-400" />
                    {st.contactPerson || 'Sem responsável'}
                  </span>
                  <span className="font-semibold text-gray-800">
                    {storePlans.length} {storePlans.length === 1 ? 'financiamento' : 'financiamentos'}
                  </span>
                </div>
                {st.phone && (
                  <p className="text-xxs text-gray-400 flex items-center gap-1">
                    <Phone className="w-3 h-3 text-gray-400" />
                    {st.phone}
                  </p>
                )}
              </div>
            </div>
          );
        })}

        {stores.length === 0 && (
          <div className="col-span-1 md:col-span-3 bg-white border border-dashed border-gray-200 rounded-xl py-12 text-center text-sm text-gray-400 flex flex-col items-center justify-center gap-2">
            <Building2 className="w-10 h-10 text-gray-300" />
            <span>Nenhuma loja cadastrada atualmente.</span>
            <button
              onClick={openAddForm}
              className={`cursor-pointer text-xs font-semibold underline mt-1 ${theme.text}`}
            >
              Criar primeira loja conveniada
            </button>
          </div>
        )}
      </div>
    </section>
  );
}
