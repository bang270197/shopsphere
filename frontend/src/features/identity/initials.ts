/** Two letters for the avatar: first and last word of the name ("Nguyễn Minh Anh" gives "NA"). */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return "?";
  const letters = words.length === 1 ? [words[0]] : [words[0], words[words.length - 1]];
  return letters.map((w) => [...w][0].toLocaleUpperCase("vi")).join("");
}
