package cz.inovatika.sdnnt.index.imports;


import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.InputStream;
import java.util.*;
import java.util.function.Consumer;

public class XMLReadSupport {

    private InputStream inputStream;
    private String itemName; //TODO: Delete
    private  LinkedHashSet<String> itemsToSkip;

    public XMLReadSupport(InputStream inputStream, String itemName, LinkedHashSet<String> itemsToSkip) {
        this.inputStream = inputStream;
        this.itemName = itemName;
        this.itemsToSkip = itemsToSkip;
    }

    public void parse(
            Consumer<Map<String, String>> itemProcessor
    ) throws XMLStreamException {

        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);

        XMLStreamReader reader = factory.createXMLStreamReader(this.inputStream);
        Map<String, List<String>> currentItem = null;
        String currentElement = null;

        while (reader.hasNext()) {
            int event = reader.next();

            switch (event) {
                case XMLStreamConstants.START_ELEMENT:
                    currentElement = reader.getLocalName();

                    if (itemName.equals(currentElement)) {
                        currentItem = new HashMap<String, List<String>>();
                    } else if (currentItem != null) {
                        if ("PARAM".equals(currentElement)) {
                            handleParam(reader, currentItem);
                            currentElement = null; // Reset, aby CHARACTERS nic nezachytilo
                        } else if ("DELIVERY".equals(currentElement)) {
                            handleDelivery(reader);
                            currentElement = null;
                        }
                    }
                    break;

                case XMLStreamConstants.CHARACTERS:
                    if (currentItem != null && currentElement != null) {
                        String text = reader.getText().trim();
                        if (!text.isEmpty()) {
                            addItemValue(currentItem, currentElement, text);
                        }
                    }
                    break;

                case XMLStreamConstants.END_ELEMENT:
                    String endElement = reader.getLocalName();
                    if (itemName.equals(endElement) && currentItem != null) {
                        String id = getFirstId(currentItem);
                        if (itemsToSkip == null || !itemsToSkip.contains(id)) {
                            Map<String, String> processingItm = new HashMap<>();
                            for (var entry : currentItem.entrySet()) {
                                List<String> val = entry.getValue();
                                if (val != null && !val.isEmpty()) {
                                    processingItm.put(entry.getKey(), String.join(",", val));
                                }
                            }
                            itemProcessor.accept(processingItm);
                        }
                        currentItem = null;
                    }
                    currentElement = null;
                    break;
            }
        }
        reader.close();
    }
    private void addItemValue(Map<String, List<String>> map, String key, String value) {
        map.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
    }
    private void handleParam(XMLStreamReader reader, Map<String, List<String>> currentItem) throws XMLStreamException {
        String name = null;
        String value = null;
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String localName = reader.getLocalName();
                if ("PARAM_NAME".equals(localName)) name = reader.getElementText();
                else if ("VAL".equals(localName)) value = reader.getElementText();
            } else if (event == XMLStreamConstants.END_ELEMENT && "PARAM".equals(reader.getLocalName())) {
                if (name != null) addItemValue(currentItem, "PARAM_" + name, value);
                break;
            }
        }
    }

    private void handleDelivery(XMLStreamReader reader) throws XMLStreamException {
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.END_ELEMENT && "DELIVERY".equals(reader.getLocalName())) break;
        }
    }

    private String getFirstId(Map<String, List<String>> item) {
        List<String> idList = item.get("id");
        if (idList != null && !idList.isEmpty()) {
            return idList.getFirst();
        }
        return null;
    }
}
