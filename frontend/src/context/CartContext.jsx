import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { cartApi } from '../api'
import { useAuth } from './AuthContext'

const CartContext = createContext(null)
const EMPTY = { items: [], totalItems: 0, totalAmount: 0 }

/**
 * Giỏ tour lưu trong CSDL theo tài khoản (phải đăng nhập); context giữ bản sao để hiển thị và đếm số trên header.
 * Chưa đăng nhập thì giỏ rỗng và không gọi API. Đổi tài khoản / đăng xuất thì tải lại giỏ của người hiện tại.
 */
export function CartProvider({ children }) {
  const [cart, setCart] = useState(EMPTY)
  const { user, loading: authLoading } = useAuth()
  const userId = user?.id ?? null
  // Giỏ đang hiển thị là của tài khoản nào: chỉ coi là "đã tải xong" khi khớp người đang đăng nhập,
  // để trang đặt tour không tưởng giỏ trống trong lúc chờ tải giỏ của tài khoản vừa đăng nhập
  const [loadedFor, setLoadedFor] = useState(undefined)
  const loading = authLoading || loadedFor !== userId

  const refresh = useCallback(async () => {
    if (userId == null) {
      setCart(EMPTY)
      setLoadedFor(null)
      return
    }
    try {
      setCart(await cartApi.get())
    } catch {
      setCart(EMPTY)
    } finally {
      setLoadedFor(userId)
    }
  }, [userId])

  useEffect(() => {
    if (!authLoading) refresh()
  }, [refresh, authLoading])

  const run = useCallback(async (fn) => {
    const next = await fn()
    setCart(next)
    return next
  }, [])

  const value = useMemo(
    () => ({
      cart,
      loading,
      count: cart.items.length,
      refresh,
      add: (body) => run(() => cartApi.add(body)),
      update: (tourId, body) => run(() => cartApi.update(tourId, body)),
      remove: (tourId) => run(() => cartApi.remove(tourId)),
      clear: () => run(() => cartApi.clear()),
    }),
    [cart, loading, refresh, run],
  )

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useCart() {
  const ctx = useContext(CartContext)
  if (!ctx) throw new Error('useCart phải được dùng bên trong <CartProvider>')
  return ctx
}
