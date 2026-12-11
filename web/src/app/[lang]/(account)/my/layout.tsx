import { Sidebar } from "@/features/my/shared/Sidebar";

export default function MyLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex flex-col gap-6 lg:flex-row lg:gap-10">
      <Sidebar />
      <div className="min-w-0 flex-1 lg:mx-auto lg:max-w-[max(80rem,75%)]">{children}</div>
    </div>
  );
}
