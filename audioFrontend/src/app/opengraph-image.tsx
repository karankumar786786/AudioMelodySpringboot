import { ImageResponse } from "next/og";

export const alt = "One Melody — Lossless Audio & Music Streaming";
export const size = {
  width: 1200,
  height: 630,
};
export const contentType = "image/png";

export default function OpenGraphImage() {
  return new ImageResponse(
    (
      <div
        style={{
          width: "100%",
          height: "100%",
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          justifyContent: "center",
          backgroundColor: "#000000",
          backgroundImage:
            "radial-gradient(circle at 50% 35%, rgba(155, 140, 255, 0.22), rgba(0, 0, 0, 0) 60%)",
          color: "#ffffff",
          fontFamily: "sans-serif",
          padding: "64px",
        }}
      >
        <div
          style={{
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            width: 108,
            height: 108,
            borderRadius: 28,
            backgroundColor: "#15131c",
            border: "1px solid rgba(255,255,255,0.14)",
            marginBottom: 32,
            fontSize: 54,
            fontWeight: 900,
          }}
        >
          ♪
        </div>
        <div
          style={{
            fontSize: 78,
            fontWeight: 900,
            letterSpacing: "-0.04em",
            lineHeight: 1.05,
            marginBottom: 18,
          }}
        >
          One Melody
        </div>
        <div
          style={{
            fontSize: 30,
            color: "#b4aec4",
            letterSpacing: "-0.01em",
            textAlign: "center",
            maxWidth: 820,
          }}
        >
          Lossless Audio &amp; Music Streaming — Smart Radio, Synced Lyrics &amp; Music Videos
        </div>
        <div
          style={{
            marginTop: 40,
            fontSize: 22,
            color: "#7d7790",
            letterSpacing: "0.02em",
          }}
        >
          one-melody.one-org.me
        </div>
      </div>
    ),
    {
      ...size,
    },
  );
}
