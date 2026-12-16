/** Player ka background (gaane ke rang se). */
import React from "react";

/** PlayerBackground ke props. */
interface PlayerBackgroundProps {
  posterUrl: string;
}

/** Player background component. */
export const PlayerBackground: React.FC<PlayerBackgroundProps> = () => {
  return (
    <div className="absolute inset-0 pointer-events-none bg-background" />
  );
};
