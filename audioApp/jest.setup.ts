// Wo native modules jinka nakli (mock) version jest-expo khud nahi deta - yahan dete hain.
jest.mock("@react-native-async-storage/async-storage", () =>
  require("@react-native-async-storage/async-storage/jest/async-storage-mock"),
);
