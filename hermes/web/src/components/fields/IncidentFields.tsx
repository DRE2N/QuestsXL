import { createContext, useContext } from 'react';

/** What the fields of an incident offer beyond those of an event. */
export type IncidentFields = { /** The places that are picked for each run. */ places: string[]; /** Living regions fill in enemies and numbers. */ regional: boolean };

const Context = createContext<IncidentFields | null>(null);

export const IncidentFieldsProvider = Context.Provider;

export const useIncidentFields = () => useContext(Context);
