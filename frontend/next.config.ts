import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // Stop `next dev` from generating an AGENTS.md inside the app (the hub owns agent docs).
  agentRules: false,
  experimental: { agentUpgrade: false },
};

export default nextConfig;

