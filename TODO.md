# TODO

## Cooperados

- [ ] Buscar cooperado por nome ou e-mail. Hoje a consulta aceita apenas UUID (`GET /associates/{id}`).
  - Backend: criar endpoint de busca (ex.: `GET /associates?name=&email=`), com índice nas colunas e migration Flyway se necessário.
  - Frontend: trocar o campo "UUID do cooperado" em `frontend/src/features/associates/AssociatesPage.tsx` por busca livre, listando os resultados para seleção.
