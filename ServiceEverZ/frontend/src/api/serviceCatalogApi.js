// serviceCatalogApi.js
const BASE_URL = 'http://localhost:8080/api/service-catalog';
const authHeader = () => ({ Authorization: `Bearer ${localStorage.getItem('sez_token') || ''}` });
 
/* ── Service Types ── */
export const getServiceTypes = async (activeOnly = false) => {
  const res = await fetch(`${BASE_URL}/serviceTypes?activeOnly=${activeOnly}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const createServiceType = async (body) => {
  const res = await fetch(`${BASE_URL}/serviceTypes`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const updateServiceType = async (id, body) => {
  const res = await fetch(`${BASE_URL}/serviceTypes/${id}`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const deleteServiceType = async (id) => {
  let res = await fetch(`${BASE_URL}/serviceTypes/${id}`, {
    method: 'DELETE', headers: authHeader(),
  });
  return res;
};
 
/* ── Categories ── */
export const getCategoriesByType = async (typeId, activeOnly = false) => {
  const res = await fetch(`${BASE_URL}/categories?serviceTypeId=${typeId}&activeOnly=${activeOnly}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const getServiceCategories = async (activeOnly = false) => {
  const res = await fetch(`${BASE_URL}/categories?activeOnly=${activeOnly}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const createCategory = async (body) => {
  const res = await fetch(`${BASE_URL}/categories`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const updateCategory = async (id, body) => {
  const res = await fetch(`${BASE_URL}/categories/${id}`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const deleteCategory = async (id) => {
  return await fetch(`${BASE_URL}/categories/${id}`, {
    method: 'DELETE', headers: authHeader(),
  });
};
 
/* ── Subcategories ── */
export const getSubcategoriesByCategory = async (categoryId, activeOnly = false) => {
  const res = await fetch(`${BASE_URL}/subcategories?categoryId=${categoryId}&activeOnly=${activeOnly}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const getSubcategories = getSubcategoriesByCategory;
export const createSubcategory = async (body) => {
  const res = await fetch(`${BASE_URL}/subcategories`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const updateSubcategory = async (id, body) => {
  const res = await fetch(`${BASE_URL}/subcategories/${id}`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const deleteSubcategory = async (id) => {
  return await fetch(`${BASE_URL}/subcategories/${id}`, {
    method: 'DELETE', headers: authHeader(),
  });
};
 
/* ── Services / Items ── */
export const getItemsBySubcategory = async (subcategoryId) => {
  const res = await fetch(`${BASE_URL}/services?subcategoryId=${subcategoryId}`, {
    headers: authHeader(),
  });
  console.log(res);
 
  return { data: await res.json() };
};
export const getAllServices = async () => {
  const res = await fetch(`${BASE_URL}/services`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const getServicesByCategory = async (categoryId) => {
  const res = await fetch(`${BASE_URL}/services?categoryId=${categoryId}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const getServiceById = async (id) => {
  const res = await fetch(`${BASE_URL}/services/${id}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const createService = async (body) => {
  const res = await fetch(`${BASE_URL}/services`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const updateService = async (id, body) => {
  const res = await fetch(`${BASE_URL}/services/${id}`, {
    method: 'PUT', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify(body),
  });
  return { data: await res.json() };
};
export const deleteService = async (id) => {
  await fetch(`${BASE_URL}/services/${id}`, {
    method: 'DELETE', headers: authHeader(),
  });
  return { data: null };
};
 
/* ── SLA & Approval ── */
export const getServiceSla = async (serviceId) => {
  const res = await fetch(`${BASE_URL}/services/${serviceId}`, {
    headers: authHeader(),
  });
  const service = await res.json();
  return { data: { slaHours: service.slaHours ?? null } };
};
export const getApprovalWorkflow = async (serviceId) => {
  const res = await fetch(`${BASE_URL}/services/${serviceId}`, {
    headers: authHeader(),
  });
  const service = await res.json();
  if (!service.requiresApproval) return { data: [] };
  return { data: [{ level: 1, approverRole: 'Manager', mandatory: true }] };
};
 
/* ── Requests ── */
export const submitServiceRequest = async (serviceId, body) => {
  const res = await fetch(`${BASE_URL}/requests`, {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify({ serviceId, ...body, status: 'SUBMITTED', createdAt: new Date().toISOString() }),
  });
  return { data: await res.json() };
};
export const getMyRequests = async () => {
  const res = await fetch(`${BASE_URL}/requests`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const getRequestById = async (id) => {
  const res = await fetch(`${BASE_URL}/requests/${id}`, {
    headers: authHeader(),
  });
  return { data: await res.json() };
};
export const cancelRequest = async (id) => {
  const res = await fetch(`${BASE_URL}/requests/${id}`, {
    method: 'PATCH', headers: { 'Content-Type': 'application/json', ...authHeader() },
    body: JSON.stringify({ status: 'CANCELLED' }),
  });
  return { data: await res.json() };
};
 