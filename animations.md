# Animações — CoopPay

Complementa o `design.md`. Princípio: movimento discreto e funcional (confiança e clareza financeira). Animação serve para dar feedback ou orientar, nunca para decorar.

---

## 1. Tokens de Movimento

```css
:root {
  --motion-fast: 120ms;   /* hover, focus, toggles */
  --motion-base: 200ms;   /* botões, inputs, cores, bordas */
  --motion-slow: 320ms;   /* dialogs, painéis, troca de página */

  --ease-out: cubic-bezier(0.23, 1, 0.32, 1);      /* entradas, saídas e feedback */
  --ease-in-out: cubic-bezier(0.77, 0, 0.175, 1); /* mudanças de estado e deslocamento */
}
```

> Declarar em `frontend/src/design/tokens.css`. Transições existentes (`0.2s ease`, `0.25s ease`) devem migrar para estes tokens ao serem tocadas; não é necessário refatorar tudo de uma vez.

---

## 2. Padrões

| Situação | Propriedade | Duração | Easing |
| --- | --- | --- | --- |
| Hover/focus de botão e link (`@media (hover: hover) and (pointer: fine)`) | `background-color`, `color`, `border-color` | `--motion-fast` | `ease` |
| Feedback tátil (`:active`) de botão | `transform: scale(0.97)` | `160ms` | `--ease-out` |
| Hover de linha de tabela (`@media (hover: hover) and (pointer: fine)`) | `background-color` | instantâneo (sem transição) | — |
| Dialog / modal (`ConfirmDialog`) entrando | `opacity` + `transform: translateY(8px) scale(0.96) → translateY(0) scale(1)` | `--motion-slow` | `--ease-out` |
| Dialog / modal saindo | `opacity` + `transform: translateY(8px) scale(0.96)` | `--motion-base` | `--ease-out` |
| Toast / feedback de sucesso ou erro | `opacity` + `transform` | `--motion-base` | `--ease-out` |
| Troca de tema (claro/escuro) | `background-color`, `color`, `border-color` | `--motion-base` | `--ease-in-out` |
| Loading (skeleton / spinner) | `opacity` pulsando ou rotação | contínuo, só enquanto carrega | `linear` |

---

## 3. Regras

1. **Só `transform` e `opacity`** para movimento. Cores podem transicionar. Nunca animar `width`, `height`, `top`, `left` (causa reflow).
2. **Duração máxima: 400ms.** Acima disso a interface parece lenta.
3. **Nunca usar `ease-in` em animações de UI:** começa devagar e faz entradas/saídas parecerem lentas; entradas e saídas usam `--ease-out`.
4. **Proteger `:hover` com `@media (hover: hover) and (pointer: fine)`** para evitar estado hover preso após toque em dispositivos touch.
5. **`prefers-reduced-motion` é obrigatório:** com a preferência ativa, remover `transform` (e escalas) e deixar apenas fade curto ou transição rápida de cor.
   ```css
   @media (prefers-reduced-motion: reduce) {
     :root {
       --motion-base: 120ms;
       --motion-slow: 120ms;
     }

     dialog.coop-dialog,
     dialog.coop-dialog::backdrop {
       transition-duration: var(--motion-fast);
     }
   }
   ```
6. **Valores monetários não animam.** Saldo, valores de extrato e totais mudam instantaneamente (sem contador rolando, sem fade): o usuário precisa ler o número exato.
7. **Sem loops infinitos** fora de indicadores de loading.
8. **Não bloquear interação:** a animação nunca deve impedir clique ou foco; elementos saindo devem deixar de receber eventos (`pointer-events: none`).
9. **Foco visível não é animação opcional:** o outline de foco aparece imediatamente (sem delay).

---

## 4. Implementação

- Preferir **CSS** (`transition` / `@keyframes`) com os tokens acima.
- Não adicionar biblioteca de animação (ex.: Framer Motion) sem necessidade comprovada.
- Componentes Astryx: usar as transições nativas do componente; sobrescrever apenas via tokens, não via CSS ad hoc.
