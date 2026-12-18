/*
 * Engineering Ingegneria Informatica S.p.A.
 *
 * Copyright (C) 2023 Regione Emilia-Romagna <p/> This program is free software: you can
 * redistribute it and/or modify it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option)
 * any later version. <p/> This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
 * PARTICULAR PURPOSE. See the GNU Affero General Public License for more details. <p/> You should
 * have received a copy of the GNU Affero General Public License along with this program. If not,
 * see <https://www.gnu.org/licenses/>.
 */

package it.eng.sacerasi.test;

import java.util.List;

import javax.ejb.LocalBean;
import javax.ejb.Stateless;
import javax.ejb.TransactionAttribute;
import javax.ejb.TransactionAttributeType;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.Query;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Classe per il monitoraggio della Transactional Outbox (tabella PIG_OUTBOX_EVENT e job di cleanup)
 */
@Stateless
@LocalBean
// transazione separata: un errore SQL qui non deve marcare rollback-only quella del chiamante
@TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
public class MonitorOutbox {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorOutbox.class);

    public static final String PARAM_OUTBOX_EVENT_STUCK_NI_MIN = "PARERMT_OUTBOX_EVENT_STUCK_NI_MIN";
    public static final int OUTBOX_EVENT_STUCK_DEFAULT_MIN = 5;
    public static final String JOB_CLEANUP_OUTBOX_EVENT = "JOB_CLEANUP_OUTBOX_EVENT";

    @PersistenceContext(unitName = "SacerAsiJPA")
    private EntityManager entityManager;

    /**
     * Soglia in minuti oltre la quale un evento non elaborato è considerato stuck.
     *
     * @return valore del parametro applicativo, oppure il default (5) se assente o non valido
     */
    public int getSogliaStuckMinuti() {
        try {
            Query query = entityManager
                    .createQuery("SELECT v.dsValoreParamApplic FROM PigValoreParamApplic v "
                            + "JOIN v.pigParamApplic p WHERE p.nmParamApplic = :nmParam "
                            + "AND v.tiAppart = 'APPLIC'");
            query.setParameter("nmParam", PARAM_OUTBOX_EVENT_STUCK_NI_MIN);
            @SuppressWarnings("unchecked")
            List<String> res = query.getResultList();
            if (!res.isEmpty() && StringUtils.isNotBlank(res.get(0))) {
                int minuti = Integer.parseInt(res.get(0).trim());
                if (minuti > 0) {
                    return minuti;
                }
            }
        } catch (Exception e) {
            LOG.warn("Parametro {} non leggibile, uso il default di {} minuti",
                    PARAM_OUTBOX_EVENT_STUCK_NI_MIN, OUTBOX_EVENT_STUCK_DEFAULT_MIN, e);
        }
        return OUTBOX_EVENT_STUCK_DEFAULT_MIN;
    }

    /**
     * Conta gli eventi non elaborati e creati prima della soglia indicata. CREATED_AT e' in UTC: il
     * confronto avviene con SYS_EXTRACT_UTC(SYSTIMESTAMP).
     *
     * @param minuti soglia in minuti
     *
     * @return numero di eventi stuck
     */
    public long contaEventiStuck(int minuti) {
        Query query = entityManager.createNativeQuery(
                "select count(*) from SACER_PING.PIG_OUTBOX_EVENT where PROCESSED = 0 "
                        + "and CREATED_AT < SYS_EXTRACT_UTC(SYSTIMESTAMP) - NUMTODSINTERVAL(:minuti, 'MINUTE')");
        query.setParameter("minuti", minuti);
        return ((Number) query.getSingleResult()).longValue();
    }

    /**
     * Legge lo stato del job Oracle Scheduler.
     *
     * @param jobName nome del job
     *
     * @return array {ENABLED, FAILURE_COUNT, STATE} oppure null se il job non esiste
     */
    public Object[] leggiStatoJob(String jobName) {
        Query query = entityManager
                .createNativeQuery("select ENABLED, FAILURE_COUNT, STATE from ALL_SCHEDULER_JOBS "
                        + "where OWNER = 'SACER_PING' and JOB_NAME = :jobName");
        query.setParameter("jobName", jobName);
        @SuppressWarnings("unchecked")
        List<Object[]> res = query.getResultList();
        return res.isEmpty() ? null : res.get(0);
    }
}
