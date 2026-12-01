import { Banner } from '@astryxdesign/core/Banner';
import { Button } from '@astryxdesign/core/Button';
import { Card } from '@astryxdesign/core/Card';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useRef, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { ApiError } from '../../shared/api/http';
import { useAccessibleFormValidation } from '../../shared/hooks/useAccessibleFormValidation';
import { createAssociate } from './api';
import { loadRecentAssociates, saveRecentAssociates } from './recent';
import type { AssociateResponse, AssociateType } from './types';

export function CreateAssociatePage() {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const formRef = useRef<HTMLFormElement>(null);
  useAccessibleFormValidation(formRef);

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [type, setType] = useState<AssociateType>('INDIVIDUAL');
  const [created, setCreated] = useState<AssociateResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  const reset = () => {
    setName('');
    setEmail('');
    setPassword('');
    setType('INDIVIDUAL');
    formRef.current?.reset();
  };

  const mutation = useMutation({
    mutationFn: createAssociate,
    onSuccess: (result) => {
      queryClient.setQueryData(['associate', result.id], result);
      saveRecentAssociates([
        result,
        ...loadRecentAssociates().filter((item) => item.id !== result.id),
      ]);
      reset();
      setCreated(result);
    },
    onError: (err) => {
      setError(err instanceof ApiError ? err.message : 'Não foi possível cadastrar o cooperado.');
    },
  });

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!event.currentTarget.checkValidity()) return;
    setError(null);
    mutation.mutate({ name: name.trim(), email: email.trim(), password, type });
  };

  if (created) {
    return (
      <section className="coop-done" role="status">
        <span className="coop-done-icon" aria-hidden="true">
          ✓
        </span>
        <h2 className="coop-card-title">Cooperado cadastrado</h2>
        <p className="coop-hint">
          {created.name} ({created.email}) foi cadastrado com sucesso.
        </p>
        <div style={{ display: 'flex', gap: 16, flexWrap: 'wrap' }}>
          <Button variant="primary" label="Cadastrar outro cooperado" onClick={() => setCreated(null)} />
          <Button
            variant="secondary"
            label="Ver cooperado"
            onClick={() => navigate('/associates', { state: { selectedId: created.id } })}
          />
        </div>
      </section>
    );
  }

  return (
    <>
      {error && (
        <Banner
          status="error"
          title="Falha ao cadastrar cooperado"
          description={error}
          isDismissable
          dismissLabel="Fechar aviso"
          onDismiss={() => setError(null)}
        />
      )}

      <Card padding={5}>
        <div className="coop-card-header">
          <h2 className="coop-card-title">
            <span className="sicredi-dot" aria-hidden="true" />
            Dados do cooperado
          </h2>
        </div>

        <form ref={formRef} className="coop-form" onSubmit={handleSubmit}>
          <div className="coop-form-grid">
            <div className="coop-field is-full">
              <label htmlFor="create-name" className="coop-label">
                Nome completo
              </label>
              <span id="create-name-hint" className="coop-hint">
                Nome civil ou razão social do cooperado
              </span>
              <input
                id="create-name"
                name="name"
                type="text"
                required
                minLength={2}
                autoComplete="name"
                className="coop-input"
                aria-describedby="create-name-hint"
                data-error="create-name-error"
                value={name}
                onChange={(e) => setName(e.target.value)}
              />
              <div id="create-name-error" className="error-msg">
                <span role="img" aria-label="Erro">
                  ❌
                </span>{' '}
                Informe o nome completo (mínimo 2 caracteres).
              </div>
            </div>

            <div className="coop-field">
              <label htmlFor="create-email" className="coop-label">
                E-mail
              </label>
              <span id="create-email-hint" className="coop-hint">
                Formato esperado: nome@cooppay.com
              </span>
              <input
                id="create-email"
                name="email"
                type="email"
                required
                autoComplete="email"
                className="coop-input"
                aria-describedby="create-email-hint"
                data-error="create-email-error"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
              <div id="create-email-error" className="error-msg">
                <span role="img" aria-label="Erro">
                  ❌
                </span>{' '}
                Digite um endereço de e-mail válido, como nome@cooppay.com.
              </div>
            </div>

            <div className="coop-field">
              <label htmlFor="create-type" className="coop-label">
                Tipo de cooperado
              </label>
              <span id="create-type-hint" className="coop-hint">
                Selecione Pessoa Física ou Jurídica
              </span>
              <select
                id="create-type"
                name="type"
                required
                className="coop-select"
                aria-describedby="create-type-hint"
                data-error="create-type-error"
                value={type}
                onChange={(e) => setType(e.target.value as AssociateType)}
              >
                <option value="INDIVIDUAL">Pessoa Física</option>
                <option value="COMPANY">Pessoa Jurídica</option>
              </select>
              <div id="create-type-error" className="error-msg">
                <span role="img" aria-label="Erro">
                  ❌
                </span>{' '}
                Selecione o tipo do cooperado.
              </div>
            </div>

            <div className="coop-field is-full">
              <label htmlFor="create-password" className="coop-label">
                Senha de acesso
              </label>
              <span id="create-password-hint" className="coop-hint">
                Mínimo de 6 caracteres para cadastro inicial
              </span>
              <input
                id="create-password"
                name="password"
                type="password"
                required
                minLength={6}
                autoComplete="new-password"
                className="coop-input"
                aria-describedby="create-password-hint"
                data-error="create-password-error"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
              <div id="create-password-error" className="error-msg">
                <span role="img" aria-label="Erro">
                  ❌
                </span>{' '}
                A senha precisa ter pelo menos 6 caracteres.
              </div>
            </div>
          </div>

          <div className="coop-form-actions">
            <Button type="button" variant="secondary" label="Limpar" onClick={reset} />
            <Button
              type="submit"
              variant="primary"
              label="Cadastrar cooperado"
              isLoading={mutation.isPending}
            />
          </div>
        </form>
      </Card>
    </>
  );
}
