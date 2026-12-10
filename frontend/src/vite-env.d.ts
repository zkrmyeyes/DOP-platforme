/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** S83 : « true » active les maquettes d'API (MSW) avec `npm run dev` ; sans effet sur le build de production. */
  readonly VITE_USE_MOCKS?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
