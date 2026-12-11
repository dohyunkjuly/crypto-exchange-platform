import "@testing-library/jest-dom/vitest";

process.env.NEXT_PUBLIC_BFF_URL ??= "http://localhost:8081";
process.env.NEXT_PUBLIC_EXCHANGE_NAME ??= "Crypto Exchange";
