package cz.inovatika.sdnnt.services.impl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.apache.commons.lang3.tuple.Pair;
import org.apache.commons.mail.EmailException;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.request.SolrQuery;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.common.SolrDocument;
import org.apache.solr.common.SolrDocumentList;
import org.apache.solr.common.SolrInputDocument;
import org.apache.solr.common.params.CursorMarkParams;
import org.json.JSONArray;
import org.json.JSONObject;

import cz.inovatika.sdnnt.Options;
import cz.inovatika.sdnnt.index.Indexer;
import cz.inovatika.sdnnt.indexer.models.NotificationInterval;
import cz.inovatika.sdnnt.indexer.models.notifications.AbstractNotification;
import cz.inovatika.sdnnt.indexer.models.notifications.AbstractNotification.TYPE;
import cz.inovatika.sdnnt.indexer.models.notifications.NotificationFactory;
import cz.inovatika.sdnnt.indexer.models.notifications.RuleNotification;
import cz.inovatika.sdnnt.indexer.models.notifications.SimpleNotification;
import cz.inovatika.sdnnt.model.CuratorItemState;
import cz.inovatika.sdnnt.model.PublicItemState;
import cz.inovatika.sdnnt.model.User;
import cz.inovatika.sdnnt.services.MailService;
import cz.inovatika.sdnnt.services.NotificationsService;
import cz.inovatika.sdnnt.services.UserController;
import cz.inovatika.sdnnt.services.exceptions.NotificationsException;
import cz.inovatika.sdnnt.services.exceptions.UserControlerException;
import cz.inovatika.sdnnt.utils.MarcRecordFields;
import cz.inovatika.sdnnt.utils.SolrJUtilities;
import cz.inovatika.sdnnt.utils.StringUtils;

public class NotificationServiceImpl implements NotificationsService {

    static final Logger LOGGER = Logger.getLogger(NotificationServiceImpl.class.getName());

    // regular users
    private UserController userControler;
    // shib users
    private UserController shibUsersController;

    private MailService mailService;

    public NotificationServiceImpl(UserController userControler, MailService mailService) {
        this.userControler = userControler;
        this.mailService = mailService;
    }
    
    public NotificationServiceImpl(UserController userControler, UserController shibUsersController,
            MailService mailService) {
        super();
        this.userControler = userControler;
        this.shibUsersController = shibUsersController;
        this.mailService = mailService;
    }



    @Override
    public List<AbstractNotification> findNotificationsByUser(String username) throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                return iterateNotification(client, filterUserName(username));
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    
    @Override
    public AbstractNotification findNotificationByUserAndId(String username, String id) throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                List<AbstractNotification> iterateNotification = iterateNotification(client, filterUserNameAndId(username, id));
                if (!iterateNotification.isEmpty()) {
                    return iterateNotification.getFirst();
                } else return null;
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    @Override
    public List<AbstractNotification> findNotificationByInterval(NotificationInterval interval, TYPE type)
            throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                return iterateNotification(client, filterIntervalAndType(interval, type));
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    @Override
    public List<AbstractNotification> findNotificationsByUserAndInterval(String username, NotificationInterval interval)
            throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                return iterateNotification(client, filterUserAndInterval(username, interval));
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    @Override
    public List<AbstractNotification> findNotificationsByUserAndInterval(String username, NotificationInterval interval,
            TYPE type) throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                List<AbstractNotification> iterateNotification = iterateNotification(client, filterUserIntervalAndType(username, interval, type));
                if (type.equals(TYPE.simple)) {
                    iterateNotification.addAll(iterateNotification(client, filterUserIntervalAndNotType(username, interval)));
                }
                return iterateNotification;
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    @Override
    public List<AbstractNotification> findNotificationsByUser(String username, TYPE type)
            throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                List<AbstractNotification> iterateNotification = iterateNotification(client, filterUserNameAndType(username, type));
                if (type.equals(TYPE.simple)) {
                    iterateNotification.addAll(iterateNotification(client, filterUserAndNotType(username)));
                }
                return iterateNotification;
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    private List<AbstractNotification> iterateNotification(SolrClient client, String filter)
            throws SolrServerException, IOException {

        List<AbstractNotification> notifications = new ArrayList<>();
        SolrQuery q = new SolrQuery(filter).setSort("id", SolrQuery.ORDER.desc).setRows(1000);

        iteration(client, "notifications", CursorMarkParams.CURSOR_MARK_START, q, (doc) -> {
            AbstractNotification notif = NotificationFactory.fromSolrDoc(doc);
            notifications.add(notif);
            return doc;
        });

        return notifications;
    }
    private String filterUserNameAndId(String username, String id) {
        return "user:" + username + " AND id:" + id;
    }

    private String filterUserName(String username) {
        return "user:" + username;
    }

    private String filterUserAndNotType(String username) {
        return "user:" + username + " AND -type:*";
    }
    private String filterUserNameAndType(String username, TYPE type) {
        return "user:" + username + " AND type:" + type.name();
    }

    private String filterIntervalAndType(NotificationInterval interval, TYPE type) {
        return "periodicity:" + interval + " AND type:" + type.name();
    }
    
    private String filterUserIntervalAndNotType(String username, NotificationInterval interval) {
        return "user:\"" + username + "\" AND "+ "periodicity:" + interval + " AND -type:*";
    }
    
    private String filterUserIntervalAndType(String username, NotificationInterval interval, TYPE type) {
        return "user:\"" + username + "\" AND "+ "periodicity:" + interval + " AND type:" + type.name();
    }

    private String filterUserAndInterval(String username, NotificationInterval interval) {
        return "user:\"" + username + "\" AND "+ "periodicity:" + interval;
    }
    
    @Override
    public List<AbstractNotification> findNotificationsByInterval(NotificationInterval interval)
            throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                List<AbstractNotification> notifications = new ArrayList<>();
                SolrQuery q = new SolrQuery("periodicity:" + interval.name()).setSort("id", SolrQuery.ORDER.desc)
                        .setRows(1000);

                iteration(client, "notifications", CursorMarkParams.CURSOR_MARK_START, q, (doc) -> {
                    AbstractNotification notif = NotificationFactory.fromSolrDoc(doc);
                    notifications.add(notif);
                    return doc;
                });
                return notifications;
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            throw new NotificationsException(e);
        }
    }

    @Override
    public SimpleNotification saveSimpleNotification(SimpleNotification notification) throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                notification.makeSureId();
                client.add("notifications", notification.toSolrDocument());
                //client.commit();
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
            
            SolrDocument sDoc = client.getById("notifications",notification.getId());
            return (SimpleNotification) NotificationFactory.fromSolrDoc(sDoc);
        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
        }
        return null;
    }


    @Override
    public void processNotifications(NotificationInterval interval)
            throws NotificationsException, UserControlerException {
            
        long start = System.currentTimeMillis();
        LOGGER.info(String.format("Processing notification interval '%s'", interval));
        // Notifications
        Map<String, List<String>> identsMapping = new HashMap<>();
        Map<String, List<Map<String, String>>> docsMapping = new HashMap<>();
        

        // notifikace pro shib users 
        // vzit vsechny uzivatele, kteri maji nastaveny interval 
        List<User> simpleNotificationUsers = userControler.findUsersByNotificationInterval(interval.name());
        List<User> allUsers = userControler.getAll();
        
        if (this.shibUsersController != null) {
            List<User> shibUsers = this.shibUsersController.findUsersByNotificationInterval(interval.name());
            if (shibUsers != null && !shibUsers.isEmpty()) {
                simpleNotificationUsers.addAll(shibUsers);
            }
            
            List<User> allShibUsers = this.shibUsersController.getAll();
            if (allShibUsers != null && !allShibUsers.isEmpty()) {
                allUsers.addAll(allShibUsers);
            }
        }
        
        

        simpleNotificationUsers.stream().forEach(user -> {
            LOGGER.fine("Processing simple  notifications for user "+user.getUsername());
            try {
                final List<String> docIdents = new ArrayList<>();
                final List<Map<String, String>> documents = new ArrayList<>();

                List<Map<String,String>> simpleNotifications = processSimpleNotification(user, interval);
                simpleNotifications.stream().forEach(doc-> {
                    String ident = doc.get(MarcRecordFields.IDENTIFIER_FIELD);
                    if (!docIdents.contains(ident)) {
                        docIdents.add(ident);
                        documents.add(doc);
                    }
                });
                
                identsMapping.put(user.getUsername(), docIdents);
                docsMapping.put(user.getUsername(), documents);
                
            } catch (UserControlerException | NotificationsException  e) {
               LOGGER.log(Level.SEVERE, e.getMessage(),e);
            }
        });

        LOGGER.info("Notified users : "+identsMapping.keySet()+".");

        allUsers.stream().forEach(user -> {
            try {
                if (user.getUsername() != null && StringUtils.isAnyString(user.getUsername())) {
                    final List<String> docIdents = new ArrayList<>();
                    final List<Map<String, String>> documents = new ArrayList<>();
                    List<Map<String, String>> ruleNotifications = processRuleBasedNotification(user, interval);
                    for (Map<String,String> doc : ruleNotifications) {
                        String ident = doc.get(MarcRecordFields.IDENTIFIER_FIELD);
                        boolean containsRuleBased = docIdents.contains(ident);
                        boolean containsSimple = identsMapping.containsKey(user.getUsername()) && identsMapping.get(user.getUsername()).contains(ident);
                        if (!containsRuleBased && !containsSimple) {
                            docIdents.add(ident);
                            documents.add(doc);
                        }
                    }
                    if (!identsMapping.containsKey(user.getUsername())) {
                        identsMapping.put(user.getUsername(), docIdents);
                    } else {
                        identsMapping.get(user.getUsername()).addAll(docIdents);
                    }
                    
                    if (!docsMapping.containsKey(user.getUsername())) {
                        docsMapping.put(user.getUsername(), documents);
                    } else {
                        docsMapping.get(user.getUsername()).addAll(documents);
                    }
                } else {
                    LOGGER.warning("Missing username ! User:"+user);
                }
            } catch (NotificationsException | IOException e) {
                LOGGER.log(Level.SEVERE,e.getMessage(),e);
            }
            
        });
        
        docsMapping.keySet().stream().forEach(username-> {
            try {
                List<Map<String, String>> list = docsMapping.get(username);
                if (!list.isEmpty()) {
                    User user = this.userControler.findUser(username);
                    if (user  == null) {
                        user = this.shibUsersController.findUser(username);
                    }
                    if (user != null) {
                        List<Map<String, String>> documents =docsMapping.get(username);
                        deliverNotification(interval, user, new ArrayList<>(documents));
                    } else {
                        LOGGER.log(Level.WARNING, String.format("Cannot find user %s", username));
                    }
                }
            } catch (UserControlerException e) {
                LOGGER.log(Level.SEVERE,e.getMessage(),e);
            }
        });
        LOGGER.info(String.format("FINISHED. Notification:'%s'. TotalTime: %d", interval.name() , (System.currentTimeMillis() - start)));
    }

    protected List<Map<String, String>> processRuleBasedNotification(User user, NotificationInterval interval) throws NotificationsException, IOException {
        // vlastni notifikace - join
        List<AbstractNotification> notificationsByInterval = this.findNotificationsByUserAndInterval(user.getUsername(), interval, TYPE.rule);
        String  fqCatalog = fCatalogFilter(interval);
        final List<Map<String, String>> documents = new ArrayList<>();
        try (SolrClient client = SolrJUtilities.buildClient()) {
            
            notificationsByInterval.stream().forEach(notif-> {
                RuleNotification ruleNotification = (RuleNotification) notif;
                SolrQuery q = new SolrQuery("*").setRows(1000).setSort("identifier", SolrQuery.ORDER.desc)
                        .addFilterQuery(fqCatalog)
                        .addFilterQuery(ruleNotification.provideProcessQueryFilters())
                        .setFields("identifier,datum_stavu,nazev,dntstav,license,historie_stavu,historie_kurator_stavu, kuratorstav");

                try {
                    iteration(client, "catalog", CursorMarkParams.CURSOR_MARK_START, q, (doc) -> {

                        
                        Collection<Object> dntstav = doc.getFieldValues("dntstav");
                        if (dntstav != null && dntstav.size() > 0) {
                            Collection<Object> kuratorstav = doc.getFieldValues(MarcRecordFields.KURATORSTAV_FIELD);
                            Collection<Object> license = doc.getFieldValues("license");
                            String historieStavu = doc.containsKey("historie_stavu") ?  (String) doc.getFieldValue("historie_stavu") : null;

                            String dntStavStr = dntstav.size() == 1 ? (String) new ArrayList<>(dntstav).getFirst() : dntstav.toString();
                            String kuratorStavStr = kuratorstav.size() == 1 ? (String) new ArrayList<>(kuratorstav).getFirst() : kuratorstav.toString();
                            
                            Map<String, String> map = new HashMap<>();
                            map.put("nazev", (String) doc.getFirstValue("nazev"));
                            map.put("dntstav", dntStavStr);

                            if ( license != null) {
                                map.put("license",
                                        license.size() == 1 ? (String) new ArrayList<>(license).getFirst() : license.toString());
                                
                            }
                            map.put("identifier", doc.getFieldValue("identifier").toString());
                            if (historieStavu != null) {
                                map.put("historie_stavu", historieStavu);
                            }
                            if (doc.containsKey(MarcRecordFields.HISTORIE_KURATORSTAVU_FIELD)) {
                                map.put(MarcRecordFields.HISTORIE_KURATORSTAVU_FIELD,
                                        (String) doc.getFieldValue(MarcRecordFields.HISTORIE_KURATORSTAVU_FIELD));
                            }
                            if (ruleNotification.accept(map)) {
                                if (dntStavStr.equals(PublicItemState.D.name()) || 
                                        kuratorStavStr.equals(CuratorItemState.DX.name()) || 
                                        kuratorStavStr.equals(CuratorItemState.PN.name()) || 
                                        kuratorStavStr.equals(CuratorItemState.PX.name())) {
                                } else {
                                    if (historieStavu != null) {
                                        List<Pair<String,Date>> sortedHistory = Indexer.sortedHistory(historieStavu);
                                        String comment = sortedHistory.size() > 0 ? sortedHistory.getLast().getLeft() : "";
                                        if (StringUtils.isAnyString(comment) && comment.contains("SKC_")) {
                                            // ommit
                                        } else {
                                            documents.add(map);
                                        }
                                    }
                                }
                            }
                        }

                        return doc;
                    });
                } catch (SolrServerException | IOException ex) {
                    LOGGER.log(Level.SEVERE, ex.getMessage(), ex);
                }
            });
        }
        return documents;
    }
    
    
    protected List<Map<String,String>> processSimpleNotification(User user, NotificationInterval interval)
            throws UserControlerException, NotificationsException {
        final List<Map<String, String>> documents = new ArrayList<>();
        try (SolrClient client = SolrJUtilities.buildClient()) {

            //String fqCatalog;
            String fqJoin = "{!join fromIndex=notifications from=identifier to=identifier} user:"
                    + user.getUsername();
            String  fqCatalog = fCatalogFilter(interval);
            try {
                SolrQuery q = new SolrQuery("*").setRows(1000).setSort("identifier", SolrQuery.ORDER.desc)
                        .addFilterQuery(fqCatalog)
                        .addFilterQuery(fqJoin)
                        .setFields("identifier,datum_stavu,nazev,dntstav,license,historie_stavu, kuratorstav");
                
                iteration(client, "catalog", CursorMarkParams.CURSOR_MARK_START, q, (doc) -> {

                    Collection<Object> dntstav = doc.getFieldValues("dntstav");

                    if (dntstav != null && dntstav.size() > 0) {
                        Collection<Object> kuratorstav = doc.getFieldValues(MarcRecordFields.KURATORSTAV_FIELD);
                        Collection<Object> license = doc.getFieldValues("license");

                        String dntStavStr = dntstav.size() == 1 ? (String) new ArrayList<>(dntstav).getFirst() : dntstav.toString();
                        String kuratorStavStr = kuratorstav.size() == 1 ? (String) new ArrayList<>(kuratorstav).getFirst() : kuratorstav.toString();
                        
                        String historieStavu = doc.containsKey("historie_stavu") ?  (String) doc.getFieldValue("historie_stavu") : null;
                        
                        Map<String, String> map = new HashMap<>();
                        map.put("nazev", (String) doc.getFirstValue("nazev"));
                        map.put("dntstav",dntStavStr);
                        if ( license != null) {
                            map.put("license",
                                    license.size() == 1 ? (String) new ArrayList<>(license).getFirst() : license.toString());
                            
                        }

                        map.put("identifier", doc.getFieldValue("identifier").toString());

                        if (dntStavStr.equals(PublicItemState.D.name()) || 
                                kuratorStavStr.equals(CuratorItemState.DX.name())|| 
                                kuratorStavStr.equals(CuratorItemState.PN.name())|| 
                                kuratorStavStr.equals(CuratorItemState.PX.name())) {
                            // ommiting ; or previous state was d or dx 
                        } else {
                            if (historieStavu != null) {
                                List<Pair<String,Date>> sortedHistory = Indexer.sortedHistory(historieStavu);
                                String comment = sortedHistory.size() > 0 ? sortedHistory.getLast().getLeft() : "";
                                if (StringUtils.isAnyString(comment) && comment.contains("SKC_")) {
                                    // ommit
                                } else {
                                    documents.add(map);
                                }
                            }
                        }
                    }

                    return doc;
                });
                LOGGER.log(Level.INFO, "checkNotifications finished");
            } catch (SolrServerException | IOException ex) {
                LOGGER.log(Level.SEVERE, ex.getMessage(), ex);
            }
        } catch (IOException e) {
            throw new NotificationsException(e);
        }
        return documents;
    }

    private String fCatalogFilter(NotificationInterval interval) {
        return switch (interval) {
        case den -> "datum_stavu:[NOW/DAY-1DAY TO *]";
        case tyden -> "datum_stavu:[NOW/DAY-7DAYS TO *]";
        default -> "datum_stavu:[NOW/MONTH-1MONTH TO *]";
        };
    }

    private void deliverNotification(NotificationInterval interval, User user, final List<Map<String, String>> documents) {
        if ("queue".equalsIgnoreCase(notificationEmailDelivery())) {
            queueNotificationEmail(interval, user, documents);
        } else {
            sendEmail(interval, user, documents);
        }
    }

    protected String notificationEmailDelivery() {
        return Options.getInstance().stringKey("notificationemail.delivery", "direct");
    }

    protected void queueNotificationEmail(NotificationInterval interval, User user, final List<Map<String, String>> documents) {
        if (!documents.isEmpty()) {
            LOGGER.info(String.format(
                    "Queueing notification '%s', for user '%s' with email '%s'. Number of documents %d",
                    interval.name(), user.getJmeno() + " " + user.getPrijmeni(), user.getEmail(),
                    documents.size()));
            try (SolrClient client = SolrJUtilities.buildClient()) {
                SolrInputDocument event = notificationEventDocument(interval, user, documents);
                client.add("notification_events", event);
                SolrJUtilities.quietCommit(client, "notification_events");
            } catch (IOException | SolrServerException e) {
                LOGGER.log(Level.WARNING, String.format("Problem with queueing email to %s due %s",
                        user.getEmail(), e.getMessage()), e);
            }
        } else {
            LOGGER.info(String.format("No changed documents for user  %s and interval %s", user.getUsername(), interval));
        }
    }

    private SolrInputDocument notificationEventDocument(NotificationInterval interval, User user,
            List<Map<String, String>> documents) {
        Date now = new Date();
        String userName = user.getJmeno() + " " + user.getPrijmeni();
        String eventKey = notificationEventKey(interval, user, documents);
        JSONObject payload = new JSONObject();
        payload.put("recipient", user.getEmail());
        payload.put("recipient_name", userName);
        payload.put("username", user.getUsername());
        payload.put("interval", interval.name());
        payload.put("documents", new JSONArray(documents));

        String eventHash = sha256(payload.toString());

        SolrInputDocument document = new SolrInputDocument();
        document.setField("id", "email_" + UUID.randomUUID().toString());
        document.setField("channel", "email");
        document.setField("event_type", "user_notification_email");
        document.setField("event_key", eventKey);
        document.setField("event_hash", eventHash);
        document.setField("source", "NotificationServiceImpl");
        document.setField("status", "ready");
        document.setField("created_at", now);
        document.setField("updated_at", now);
        document.setField("subject_type", "user");
        document.setField("subject_id", user.getUsername());
        document.setField("title", Options.getInstance().jsonObjKey("notificationemail") != null
                ? Options.getInstance().jsonObjKey("notificationemail").optString("subject", "Notifikace o zmene stavu")
                : "Notifikace o zmene stavu");
        document.setField("summary", String.format("Email notification for %s with %d documents", user.getUsername(),
                documents.size()));
        document.setField("payload", payload.toString());
        return document;
    }

    private String notificationEventKey(NotificationInterval interval, User user, List<Map<String, String>> documents) {
        List<String> identifiers = new ArrayList<>();
        for (Map<String, String> document : documents) {
            String identifier = document.get(MarcRecordFields.IDENTIFIER_FIELD);
            if (identifier != null) {
                identifiers.add(identifier);
            }
        }
        Collections.sort(identifiers);
        return user.getUsername() + "|" + interval.name() + "|" + String.join(",", identifiers);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : bytes) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void sendEmail(NotificationInterval interval, User user, final List<Map<String, String>> documents) {
        if (!documents.isEmpty()) {
            LOGGER.info(String.format(
                    "Processing notification '%s', for user '%s' with email '%s'. Number of documents %d",
                    interval.name(), user.getJmeno() + " " + user.getPrijmeni(), user.getEmail(),
                    documents.size()));
            Pair<String, String> pair = Pair.of(user.getEmail(),
                    user.getJmeno() + " " + user.getPrijmeni());
            try {
                mailService.sendNotificationEmail(pair, documents);
            } catch (IOException | EmailException e) {
                LOGGER.log(Level.WARNING, String.format("Problem with sending email to %s due %s",
                        e.getMessage(), user.getEmail()));
                LOGGER.throwing(this.getClass().getName(), "processNotifications", e);
            }
        } else {
            LOGGER.info(String.format("No changed documents for user  %s and interval %s", user.getUsername(), interval));
        }
    }

    private void iteration(SolrClient client, String collection, String cursorMark, SolrQuery q,
            Function<SolrDocument, SolrDocument> function) throws SolrServerException, IOException {
        boolean done = false;
        while (!done) {
            q.setParam(CursorMarkParams.CURSOR_MARK_PARAM, cursorMark);
            QueryResponse qr = client.query(collection, q);
            String nextCursorMark = qr.getNextCursorMark();
            SolrDocumentList docs = qr.getResults();

            for (SolrDocument doc : docs) {
                function.apply(doc);
            }

            if (cursorMark.equals(nextCursorMark)) {
                done = true;
            }
            cursorMark = nextCursorMark;
        }
    }

    @Override
    public RuleNotification saveNotificationRule(RuleNotification notificationRule) throws NotificationsException {
        try (SolrClient client = SolrJUtilities.buildClient()) {
            try {
                notificationRule.makeSureId();
                client.add("notifications", notificationRule.toSolrDocument());
            } finally {
                SolrJUtilities.quietCommit(client, "notifications");
            }
            SolrDocument sDoc = client.getById("notifications",notificationRule.getId());
            return (RuleNotification) NotificationFactory.fromSolrDoc(sDoc);

        } catch (IOException | SolrServerException e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
            return null;
        }

    }

    @Override
    public void deleteRuleNotifications(List<RuleNotification> ruleNotifications) throws NotificationsException {
        List<String> ids = ruleNotifications.stream().map(RuleNotification::getId).collect(Collectors.toList());
        try (SolrClient client = SolrJUtilities.buildClient()) {
            client.deleteById("notifications", ids,100);
        } catch (IOException | SolrServerException  e) {
            LOGGER.log(Level.SEVERE, e.getMessage());
        }
    }
    
    
    public static void main(String[] args) {
        //NotificationServiceImpl service = 
        new NotificationServiceImpl(null, null);
    }
    
}
