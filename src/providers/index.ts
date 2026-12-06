import type { ProviderAdapter, ProviderKey } from '../core/types.js'
import { createLumos } from './lumos.js'
import { createKiryuu } from './kiryuu.js'
import { createShinigami } from './shinigami.js'
import { createManhwadesu } from './manhwadesu.js'

const factories: Record<ProviderKey, () => ProviderAdapter> = {
  lumos: createLumos,
  shinigami: createShinigami,
  kiryuu: createKiryuu,
  manhwadesu: createManhwadesu
}

/** Urutan `keys` = prioritas provider. */
export const createProviders = (keys: ProviderKey[]): ProviderAdapter[] => keys.map(k => factories[k]())
