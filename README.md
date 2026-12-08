# Seznam DNNT

Systém SDNNT je připraven ve verzi 1.0 pro zpřístupnění po ukončení testování verze 0.9.  
Zahrnuje funkcionalitu požadovanou NK + zapracovanou granularitu děl a přepracované rozšířené workflow.
Na systému probíhají optimalizace o úpravy nahlášené prostřednictvím issues.

## Automatické přechody po uplynutí lhůty

Úloha `zadost_po_minute` typu `workflow` každou minutu vybírá žádosti ve stavu
`waiting_for_automatic_process`, jejichž `deadline` už nastal. Podle pravidel
workflow provádí časové přechody souvisejících záznamů, včetně změn licence.

Vlastní `server.jobs` v `~/.sdnnt/config.json` přepíše celou sekci `jobs`
z výchozí konfigurace aplikace. Při aktualizaci existující instalace odstraňte
položky s typy `check_stav` a `zadost` a do stávající sekce `server.jobs`
vložte jednu úlohu typu `workflow` s minutovým plánem podle vzoru níže.
Poté aplikaci restartujte, aby načetla konfiguraci plánovače.

```json
"zadost_po_minute": {
  "type": "workflow",
  "cron": "0 * * * * ?"
}
```

Při ověření provozu hledejte v aplikačním logu registraci
`Job zadost_po_minute added to scheduler` a opakovaný záznam
`Job zadost_po_minute fired`. Pokud je plánovač pozastavený pomocí
`sched.state`, přeskočení úlohy se zaznamená do logu.
V kolekci Solr `zadost` vyhledejte čekající žádosti po lhůtě pomocí dotazu
`state:waiting_for_automatic_process AND deadline:[* TO NOW]`. Pro potvrzení
skutečného přechodu dohledávejte záznam `automatic switch` podle ID žádosti
a ověřte změnu stavu a případně licence v historii katalogového záznamu.
