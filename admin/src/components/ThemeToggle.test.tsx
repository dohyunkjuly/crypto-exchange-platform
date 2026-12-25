import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, test } from "vitest";
import { ThemeToggle } from "./ThemeToggle";

beforeEach(() => {
  delete document.documentElement.dataset.theme;
  localStorage.clear();
});

test("switching to dark marks the page, remembers it, and switches back", async () => {
  render(<ThemeToggle />);

  await userEvent.click(screen.getByRole("button", { name: "Switch to dark mode" }));
  expect(document.documentElement.dataset.theme).toBe("dark");
  expect(localStorage.getItem("theme")).toBe("dark");

  await userEvent.click(screen.getByRole("button", { name: "Switch to light mode" }));
  expect(document.documentElement.dataset.theme).toBeUndefined();
  expect(localStorage.getItem("theme")).toBe("light");
});

test("a page already dark offers the way back to light", () => {
  document.documentElement.dataset.theme = "dark";
  render(<ThemeToggle />);
  expect(screen.getByRole("button", { name: "Switch to light mode" })).toBeInTheDocument();
});
