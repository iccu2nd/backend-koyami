import { createApp } from './app.js'
import { config } from './config.js'

const app = await createApp(config).catch(async e => {
  console.error('Gagal start:', e)
  await new Promise(r => setTimeout(r, 60_000))
  process.exit(1)
})

process.on('unhandledRejection', reason => app.log.error({ err: reason }, 'unhandled rejection'))

for (const sig of ['SIGINT', 'SIGTERM'] as const) {
  process.once(sig, () => {
    app.log.info({ sig }, 'shutting down')
    app.close().then(
      () => process.exit(0),
      () => process.exit(1)
    )
  })
}

await app.listen({ port: config.port, host: config.host })
