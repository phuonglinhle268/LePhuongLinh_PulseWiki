/**
 * Portal chung để hiển thị các thanh thông báo (Toast) trượt từ lề phải màn hình,
 * tự động xếp chồng gọn gàng và luôn nổi trên các modal/layout.
 */

import { useEffect, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";

const TOAST_ROOT_ID = "pulsewiki-toast-root";

function getOrCreateToastRoot(): HTMLElement | null {
  if (typeof document === "undefined") {
    return null;
  }
  let root = document.getElementById(TOAST_ROOT_ID);
  if (!root) {
    root = document.createElement("div");
    root.id = TOAST_ROOT_ID;
    root.className =
      "fixed top-5 right-5 z-[120] flex flex-col items-end gap-2.5 w-[min(420px,calc(100vw-2rem))] pointer-events-none";
    document.body.appendChild(root);
  }
  return root;
}

export function ToastPortal({ children }: { children: ReactNode }) {
  const [root, setRoot] = useState<HTMLElement | null>(() => getOrCreateToastRoot());

  useEffect(() => {
    setRoot(getOrCreateToastRoot());
  }, []);

  if (!root) {
    return null;
  }

  return createPortal(children, root);
}
