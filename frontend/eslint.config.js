// 프론트엔드 정적 검사 설정. 서식은 Prettier가 맡고 여기서는 버그가 될 수 있는 코드만 찾는다.
import js from '@eslint/js';
import tseslint from 'typescript-eslint';
import reactHooks from 'eslint-plugin-react-hooks';
import globals from 'globals';
import prettier from 'eslint-config-prettier';

export default tseslint.config(
  { ignores: ['dist/**', 'node_modules/**', 'e2e-results/**'] },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    files: ['src/**/*.{ts,tsx}'],
    languageOptions: { globals: globals.browser },
    plugins: { 'react-hooks': reactHooks },
    rules: {
      // 권장 프리셋에는 React Compiler 기반 규칙이 함께 들어 있어 두 규칙만 명시해서 켠다.
      'react-hooks/rules-of-hooks': 'error',
      'react-hooks/exhaustive-deps': 'warn',
    },
  },
  {
    // 단위 테스트와 Vite 설정은 Node에서 실행된다.
    files: ['tests/**/*.js', '*.config.js', 'e2e/**/*.{ts,mjs}', 'playwright.config.ts'],
    languageOptions: { globals: { ...globals.node, ...globals.browser } },
  },
  {
    // E2E는 서버 응답 JSON을 느슨하게 읽고 expect로 검증한다. tsc 대상도 아니어서 타입 대신 any를 허용한다.
    files: ['e2e/**/*.ts'],
    rules: { '@typescript-eslint/no-explicit-any': 'off' },
  },
  {
    rules: {
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrors: 'none' },
      ],
    },
  },
  // 서식 관련 규칙을 끄므로 마지막에 둔다.
  prettier,
);
