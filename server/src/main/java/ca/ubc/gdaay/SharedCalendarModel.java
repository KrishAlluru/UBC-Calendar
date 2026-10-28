package ca.ubc.gdaay;
import java.util.ArrayList;
import java.util.HashMap;
class SharedCalendarModel{
    public static Event addEvent(EventType type, Course course, String name, HashMap<String,String> typeFields){
        //TODO: add event to SQL database
        return null;
    }
    public static Event updateEvent(EventID id, EventType type, Course course, String name, HashMap<String,String> typeFields){
        //TODO: update event in SQL database
        return null;
    }
    public static ArrayList<Event> returnFilteredEvents(String course, String beforeDate, String afterDate){
        return null;
    }
    public static Event deleteEvent(EventID id){
        return null;
    }
}